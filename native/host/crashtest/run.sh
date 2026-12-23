#!/bin/bash
# crashhandler.c 的宿主测试（只在 aarch64 Linux 主机上运行）：用一个模拟 ART 故障处理器的
# 程序验证 SIGSEGV 的三条路径——被托管的故障静默放行、真实崩溃落盘并拉起 ErrorActivity、
# 进程仍按原方式结束。
# 用法（在仓库根目录或 native/luajava 下）: bash native/host/crashtest/run.sh <crashhandler.c 所在目录>
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$(cd "$1" && pwd)"; T=$(mktemp -d); cd "$T"
cp "$SRC"/crashhandler.c . ; cp "$HERE"/harness.c . ; cp -r "$HERE"/fakejni .
mkdir logs; printf '#!/bin/sh\necho "am $*" >> "%s/am_args.txt"\n' "$PWD" > am_stub; chmod +x am_stub
cc -std=gnu99 -O1 -g -D_GNU_SOURCE -I. -I./fakejni -include float.h -o harness harness.c -lm 2>&1 | grep -E "error" ; ls harness >/dev/null || { echo "编译失败"; exit 1; }
echo "--- 1. 托管故障（模拟 Java 空指针）x 50"
./harness "$PWD/logs" "" managed
sleep 0.6
echo "日志文件数: $(ls logs | wc -l)（应为 0）"
echo "--- 2. 之前的处理器是 SIG_DFL（没有 ART）时的真实崩溃"
NO_OLD_HANDLER=1 ./harness "$PWD/logs" "$PWD/am_stub" crash; echo "父进程退出码: $? (139=SIGSEGV)"
sleep 1.5
echo "--- 3. 真实崩溃（ART 在前）"
./harness "$PWD/logs" "$PWD/am_stub" crash; echo "父进程退出码: $? (139=SIGSEGV)"
sleep 1.5
echo "日志文件数: $(ls logs | wc -l)（应为 2）"
echo "--- am 收到的参数（两行）"; cat am_args.txt
echo "--- 最后一份日志"; cat "logs/$(ls -t logs | head -1)"
rm -rf "$T"
