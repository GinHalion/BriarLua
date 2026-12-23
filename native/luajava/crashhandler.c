#include <jni.h>
#include <errno.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/types.h>
#include <sys/syscall.h>
#include <poll.h>
#include <sys/ucontext.h>

/*
 * 崩溃处理器必须遵守 async-signal-safe 约束：
 * 旧版本在信号上下文里调用 snprintf/dprintf/strsignal（stdio/locale，
 * POSIX 均未列入信号安全清单，持锁状态下死锁概率随进程复杂度上升）。
 * 本版本只使用 write/open/close/fork/exec/_exit/sigaction 等安全调用，
 * 数字格式化由本文件内手工实现（十进制/十六进制），信号名走静态表。
 */

#define BCRASH_MAX_FRAMES 48

static char g_crash_dir[512] = {0};
static char g_activity[256] = {0};
static char g_log_path[768] = {0};
static char g_am_path[256] = "/system/bin/am";
static struct sigaction g_old_sa;
static volatile sig_atomic_t g_installed = 0;
static volatile sig_atomic_t g_in_handler = 0;

#define BCRASH_NSIG 4
static const int g_fault_sigs[BCRASH_NSIG] = { SIGSEGV, SIGBUS, SIGILL, SIGFPE };
static struct sigaction g_fault_old[BCRASH_NSIG];

#define BCRASH_WAIT_POLLS 100

/* ---------- async-signal-safe 基础输出 ---------- */

static void bcrash_write_str(int fd, const char *s) {
    if (s == NULL) return;
    size_t len = strlen(s);
    while (len > 0) {
        ssize_t n = write(fd, s, len);
        if (n <= 0) break;
        s += n;
        len -= (size_t) n;
    }
}

static void bcrash_write_dec(int fd, long v) {
    char buf[24];
    char *p = buf + sizeof(buf) - 1;
    unsigned long u = (v < 0) ? (unsigned long) (-(v + 1)) + 1UL
                              : (unsigned long) v;
    *p = '\0';
    do {
        *--p = (char) ('0' + (char) (u % 10));
        u /= 10;
    } while (u > 0);
    if (v < 0) *--p = '-';
    bcrash_write_str(fd, p);
}

static void bcrash_write_hex(int fd, uint64_t v, int width) {
    char buf[19]; /* 16 hex digits + "0x" + NUL */
    char *p = buf + sizeof(buf) - 1;
    const char *hexdigits = "0123456789abcdef";
    int digits = 0;
    *p = '\0';
    do {
        *--p = hexdigits[v & 0xf];
        v >>= 4;
        digits++;
    } while (v > 0);
    while (digits < width) { /* 前导零补齐 */
        *--p = '0';
        digits++;
    }
    *--p = 'x';
    *--p = '0';
    bcrash_write_str(fd, p);
}

static void bcrash_write_signame(int fd, int sig) {
    /* strsignal() 非 async-signal-safe，改用静态表 */
    const char *name;
    switch (sig) {
        case SIGABRT: name = "Aborted"; break;
        case SIGSEGV: name = "Segmentation fault"; break;
        case SIGBUS:  name = "Bus error"; break;
        case SIGFPE:  name = "Floating point exception"; break;
        case SIGILL:  name = "Illegal instruction"; break;
        default:      name = "unknown"; break;
    }
    bcrash_write_str(fd, name);
}

/* ---------- 安全路径构建：dir + "/native_" + dec(ts) + ".log" ---------- */

static size_t bcrash_append(char *dst, size_t cap, size_t pos,
                             const char *src) {
    if (src == NULL) return pos;
    while (*src != '\0' && pos + 1 < cap) {
        dst[pos++] = *src++;
    }
    dst[pos] = '\0';
    return pos;
}

static size_t bcrash_append_dec(char *dst, size_t cap, size_t pos, long v) {
    char tmp[24];
    char *p = tmp + sizeof(tmp) - 1;
    unsigned long u = (v < 0) ? (unsigned long) (-(v + 1)) + 1UL
                              : (unsigned long) v;
    *p = '\0';
    do {
        *--p = (char) ('0' + (char) (u % 10));
        u /= 10;
    } while (u > 0);
    if (v < 0) *--p = '-';
    return bcrash_append(dst, cap, pos, p);
}

static void bcrash_build_log_path(long ts) {
    size_t pos = 0;
    pos = bcrash_append(g_log_path, sizeof(g_log_path), pos, g_crash_dir);
    pos = bcrash_append(g_log_path, sizeof(g_log_path), pos, "/native_");
    pos = bcrash_append_dec(g_log_path, sizeof(g_log_path), pos, ts);
    bcrash_append(g_log_path, sizeof(g_log_path), pos, ".log");
}

/* ---------- 寄存器/栈回溯输出 ---------- */

#if defined(__aarch64__)
static void bcrash_dump_context(int fd, ucontext_t *uc) {
    uint64_t pc = uc->uc_mcontext.pc;
    uint64_t sp = uc->uc_mcontext.sp;
    uint64_t lr = uc->uc_mcontext.regs[30];
    uint64_t fp = uc->uc_mcontext.regs[29];
    int frames = 0;

    bcrash_write_str(fd, "arch: arm64\npc:  ");
    bcrash_write_hex(fd, pc, 16); bcrash_write_str(fd, "\nlr:  ");
    bcrash_write_hex(fd, lr, 16); bcrash_write_str(fd, "\nsp:  ");
    bcrash_write_hex(fd, sp, 16); bcrash_write_str(fd, "\n");
    bcrash_write_str(fd, "backtrace (frame-pointer chain):\n");

    while (fp != 0 && (fp & 0x7) == 0 && frames < BCRASH_MAX_FRAMES) {
        uint64_t *frame = (uint64_t *) fp;
        uint64_t next_fp = frame[0];
        uint64_t ret_addr = frame[1];

        bcrash_write_str(fd, "  #");
        bcrash_write_dec(fd, frames++);
        bcrash_write_str(fd, "  pc ");
        bcrash_write_hex(fd, ret_addr, 16);
        bcrash_write_str(fd, "\n");

        if (next_fp <= fp) break;
        fp = next_fp;
    }
}
#elif defined(__arm__)
static void bcrash_dump_context(int fd, ucontext_t *uc) {
    uint32_t pc = uc->uc_mcontext.arm_pc;
    uint32_t sp = uc->uc_mcontext.arm_sp;
    uint32_t lr = uc->uc_mcontext.arm_lr;

    bcrash_write_str(fd, "arch: arm\npc:  ");
    bcrash_write_hex(fd, pc, 8); bcrash_write_str(fd, "\nlr:  ");
    bcrash_write_hex(fd, lr, 8); bcrash_write_str(fd, "\nsp:  ");
    bcrash_write_hex(fd, sp, 8); bcrash_write_str(fd, "\n");
    bcrash_write_str(fd, "backtrace: arm32 frame pointer unavailable, pc/lr only\n");
}
#else
static void bcrash_dump_context(int fd, ucontext_t *uc) {
    (void) fd;
    (void) uc;
    bcrash_write_str(fd, "arch: unsupported\n");
}
#endif


static void bcrash_write_report(int sig, siginfo_t *info, void *ctx) {
    int fd = open(g_log_path, O_CREAT | O_WRONLY | O_TRUNC, 0600);
    if (fd >= 0) {
        bcrash_write_str(fd, "BriarLua native crash report\nsignal: ");
        bcrash_write_dec(fd, sig);
        bcrash_write_str(fd, " (");
        bcrash_write_signame(fd, sig);
        bcrash_write_str(fd, ")\ncode:   ");
        bcrash_write_dec(fd, info != NULL ? info->si_code : 0);
        bcrash_write_str(fd, "\naddr:   ");
        bcrash_write_hex(fd,
                info != NULL ? (uint64_t) (uintptr_t) info->si_addr : 0ULL, 16);
        bcrash_write_str(fd, "\npid:    ");
        bcrash_write_dec(fd, (long) getpid());
        bcrash_write_str(fd, "\ntid:    ");
        bcrash_write_dec(fd, (long) syscall(SYS_gettid));
        bcrash_write_str(fd, "\ntime:   ");
        bcrash_write_dec(fd, (long) time(NULL));
        bcrash_write_str(fd, "\n\n");
        bcrash_dump_context(fd, (ucontext_t *) ctx);
        bcrash_write_str(fd,
            "\nnote: full symbolized stack trace in system tombstone and logcat.\n");
        close(fd);
    }
}

static void bcrash_launch_error_activity(int sig) {
    static const char *unknown = "Native crash";
    const char *kind = unknown;
    switch (sig) {
        case SIGABRT: kind = "Native crash (SIGABRT)"; break;
        case SIGSEGV: kind = "Native crash (SIGSEGV)"; break;
        case SIGBUS:  kind = "Native crash (SIGBUS)"; break;
        case SIGILL:  kind = "Native crash (SIGILL)"; break;
        case SIGFPE:  kind = "Native crash (SIGFPE)"; break;
        default: break;
    }
    execl(g_am_path, "am", "start",
          "-n", g_activity,
          "-f", "0x10000000",
          "--es", "EXTRA_NATIVE_CRASH_FILE", g_log_path,
          "--es", "EXTRA_EXCEPTION_TYPE", kind,
          "--es", "EXTRA_THREAD_INFO", "native",
          (char *) NULL);
    _exit(127);
}

static void bcrash_handler(int sig, siginfo_t *info, void *ctx) {
    if (g_in_handler) {
        
        signal(sig, SIG_DFL);
        raise(sig);
        _exit(1);
    }
    g_in_handler = 1;

    if (g_installed) {
        long ts = (long) time(NULL);
        bcrash_build_log_path(ts);
        bcrash_write_report(sig, info, ctx);

        pid_t pid = fork();
        if (pid == 0) {
            struct timespec ts_child;
            ts_child.tv_sec = 0;
            ts_child.tv_nsec = 400 * 1000 * 1000L;
            nanosleep(&ts_child, NULL);
            bcrash_launch_error_activity(sig);
        }

        sigaction(sig, &g_old_sa, NULL);
    }

    {
        sigset_t set;
        sigemptyset(&set);
        sigaddset(&set, sig);
        sigprocmask(SIG_UNBLOCK, &set, NULL);
    }
    raise(sig);

    signal(sig, SIG_DFL);
    raise(sig);
    _exit(1);
}

static int bcrash_pipe(int pfd[2]) {
#ifdef SYS_pipe2
    return (int) syscall(SYS_pipe2, pfd, O_CLOEXEC);
#else
    if (pipe(pfd) != 0) return -1;
    fcntl(pfd[0], F_SETFD, FD_CLOEXEC);
    fcntl(pfd[1], F_SETFD, FD_CLOEXEC);
    return 0;
#endif
}

static int bcrash_fault_index(int sig) {
    int i;
    for (i = 0; i < BCRASH_NSIG; i++) {
        if (g_fault_sigs[i] == sig) return i;
    }
    return -1;
}

static void bcrash_fault_child(int pfd, int sig, siginfo_t *info, void *ctx) {
    struct pollfd pfd_wait;
    struct timespec ts_child;
    int i;
    int dead = 1;

    pfd_wait.fd = pfd;
    pfd_wait.events = POLLIN;
    for (i = 0; i < BCRASH_WAIT_POLLS; i++) {
        char buf[1];
        ssize_t n;
        pfd_wait.revents = 0;
        if (poll(&pfd_wait, 1, 100) <= 0) continue;
        n = read(pfd, buf, 1);
        if (n > 0) {
            dead = 0;
            break;
        }
        break;
    }
    close(pfd);
    if (!dead) _exit(0);

    
    ts_child.tv_sec = 0;
    ts_child.tv_nsec = 400 * 1000 * 1000L;
    nanosleep(&ts_child, NULL);
    bcrash_build_log_path((long) time(NULL));
    bcrash_write_report(sig, info, ctx);
    bcrash_launch_error_activity(sig);
}

static void bcrash_fault_handler(int sig, siginfo_t *info, void *ctx) {
    struct sigaction *old;
    int pfd[2];
    pid_t pid;
    int saved_errno = errno;
    int idx = bcrash_fault_index(sig);

    if (g_in_handler || idx < 0) {
        signal(sig, SIG_DFL);
        raise(sig);
        _exit(1);
    }
    g_in_handler = 1;
    old = &g_fault_old[idx];

    if (old->sa_handler == SIG_DFL || old->sa_handler == SIG_IGN
            || old->sa_handler == NULL) {
        
        if (g_installed) {
            bcrash_build_log_path((long) time(NULL));
            bcrash_write_report(sig, info, ctx);
            pid = fork();
            if (pid == 0) {
                struct timespec ts_child;
                ts_child.tv_sec = 0;
                ts_child.tv_nsec = 400 * 1000 * 1000L;
                nanosleep(&ts_child, NULL);
                bcrash_launch_error_activity(sig);
            }
        }
    } else if (bcrash_pipe(pfd) == 0) {
        pid = fork();
        if (pid == 0) {
            close(pfd[1]);
            bcrash_fault_child(pfd[0], sig, info, ctx);
        }
        close(pfd[0]);
        if (pid > 0) {
            
            if (old->sa_flags & SA_SIGINFO) {
                old->sa_sigaction(sig, info, ctx);
            } else {
                old->sa_handler(sig);
            }
            {
                static const char ok = 'o';
                ssize_t ignored = write(pfd[1], &ok, 1);
                (void) ignored;
            }
        }
        close(pfd[1]);
        g_in_handler = 0;
        errno = saved_errno;
        return;
    }

    
    if (old->sa_handler != SIG_DFL && old->sa_handler != SIG_IGN
            && old->sa_handler != NULL) {
        sigaction(sig, old, NULL);
    } else {
        signal(sig, SIG_DFL);
    }
    {
        sigset_t set;
        sigemptyset(&set);
        sigaddset(&set, sig);
        sigprocmask(SIG_UNBLOCK, &set, NULL);
    }
    raise(sig);
    signal(sig, SIG_DFL);
    raise(sig);
    _exit(1);
}

JNIEXPORT void JNICALL
Java_com_briarlua_NativeCrashHandler_init(JNIEnv *env, jclass clz,
                                          jstring dir, jstring activity) {
    const char *cdir = NULL;
    const char *cact = NULL;
    struct sigaction sa;
    int i;

    (void) clz;
    if (dir == NULL || activity == NULL) return;

    cdir = (*env)->GetStringUTFChars(env, dir, NULL);
    cact = (*env)->GetStringUTFChars(env, activity, NULL);
    if (cdir == NULL || cact == NULL) {
        if (cdir != NULL) (*env)->ReleaseStringUTFChars(env, dir, cdir);
        if (cact != NULL) (*env)->ReleaseStringUTFChars(env, activity, cact);
        return;
    }
    strncpy(g_crash_dir, cdir, sizeof(g_crash_dir) - 1);
    strncpy(g_activity, cact, sizeof(g_activity) - 1);
    (*env)->ReleaseStringUTFChars(env, dir, cdir);
    (*env)->ReleaseStringUTFChars(env, activity, cact);

    memset(&sa, 0, sizeof(sa));
    sa.sa_sigaction = bcrash_handler;
    sa.sa_flags = SA_SIGINFO | SA_RESTART;
    sigemptyset(&sa.sa_mask);
    if (sigaction(SIGABRT, &sa, &g_old_sa) == 0) {
        g_installed = 1;
    }

        sa.sa_sigaction = bcrash_fault_handler;
    sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    for (i = 0; i < BCRASH_NSIG; i++) {
        memset(&g_fault_old[i], 0, sizeof(g_fault_old[i]));
        sigaction(g_fault_sigs[i], &sa, &g_fault_old[i]);
    }
}
