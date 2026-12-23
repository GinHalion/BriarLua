/* 宿主测试：模拟 ART 故障处理器，验证 crashhandler.c 对 SIGSEGV 的处理。
   用法: harness <日志目录> <am 桩路径> <模式>
   模式 managed = 被托管的故障（应静默放行）；crash = 真实崩溃（应落盘并拉起 am） */
#include <errno.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/wait.h>
#include <ucontext.h>
#include <unistd.h>
#include "crashhandler.c"

#ifndef TRACE
#define TRACE(...) do { char b[160]; int n = snprintf(b, sizeof b, __VA_ARGS__); write(2, b, n); } while (0)
#endif

static const char *g_dir, *g_am;
static volatile int g_in_java;

/* 模拟的 ART 处理器：托管故障（Java 代码里的小地址空指针）改 pc 后返回；其它转交 debuggerd（这里按默认处置结束） */
static void fake_art(int sig, siginfo_t *info, void *ctx) {
    {
        char b[128];
        int n = snprintf(b, sizeof b, "fake_art: addr=%p in_java=%d pc=%llx\n", info->si_addr, g_in_java,
                (unsigned long long) ((ucontext_t *) ctx)->uc_mcontext.pc);
        write(2, b, n);
    }
    if (g_in_java && (uintptr_t) info->si_addr < 4096) {
        ((ucontext_t *) ctx)->uc_mcontext.pc += 4;
        return;
    }
    signal(sig, SIG_DFL);
    raise(sig);
    _exit(99);
}

/* ldr x0,[x0]; ret —— x0 为 0 时空指针读 */
__attribute__((naked)) static long fault(long p) {
    __asm__ volatile("ldr x0, [x0]\nret\n");
}

static const char *keep(void *e, jstring s, void *unused) { (void) e; (void) unused; return s; }
static void release(void *e, jstring s, void *unused) { (void) e; (void) s; (void) unused; }

static struct JNINative fake_env = {keep, release};

static void install(void) {
    jclass c = NULL;
    jstring d = (jstring) g_dir, a = (jstring) "com.briarlua/com.briarlua.ErrorActivity";
    char *slot = (char *) &g_am_path;
    struct sigaction sa;
    if (strcmp(g_am, "") != 0) {
        snprintf(slot, sizeof(g_am_path), "%s", g_am);
    }
    if (getenv("NO_OLD_HANDLER") == NULL) {
        memset(&sa, 0, sizeof(sa));
        sa.sa_sigaction = fake_art;
        sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
        sigemptyset(&sa.sa_mask);
        if (sigaction(SIGSEGV, &sa, NULL) != 0) exit(2);
    }
    {
        /* 真实 JNI 的 JNIEnv 是「指向函数表的指针」的地址 */
        struct JNINative *table = &fake_env;
        Java_com_briarlua_NativeCrashHandler_init((JNIEnv) &table, c, d, a);
    }
    if (!g_installed) exit(3);
    {
        struct sigaction cur;
        sigaction(SIGSEGV, NULL, &cur);
        TRACE("SIGSEGV handler now %p (ours %p fake_art %p) flags %x\n", (void *) cur.sa_sigaction,
                (void *) bcrash_fault_handler, (void *) fake_art, cur.sa_flags);
    }
}

int main(int argc, char **argv) {
    long r;
    if (argc < 4) return 2;
    g_dir = argv[1];
    g_am = argv[2];
    install();
    if (strcmp(argv[3], "managed") == 0) {
        g_in_java = 1;
        fprintf(stderr, "calling fault, in_java=%d\n", g_in_java);
        for (int i = 0; i < 50; i++) {
            r = fault(0);
            if (r != 0) break;
        }
        printf("managed faults survived x50, r=%ld, in_handler=%d\n", r, (int) g_in_handler);
        fflush(stdout);
        return 0;
    }
    g_in_java = 0;
    r = fault(0);
    printf("NOT REACHED %ld\n", r);
    return 1;
}
