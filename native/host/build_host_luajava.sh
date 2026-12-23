#!/bin/bash
# 主机版 libluajava：把 Android 版用到的同一份 C 源码（lua + luajava）编译成桌面 JVM 能加载的
# 共享库，供 app 的 JVM 单元测试（BridgeLuaTest）在真实桥接层上做回归。
# Android 版 libluajava.so 仍由 ndk-build 按 native/Android.mk.luajava 生成，本脚本不参与 APK。
#
# 用法: native/host/build_host_luajava.sh [输出目录]
#   需要本机有 JDK 头文件（$JAVA_HOME/include）、zlib 开发包和 C 编译器（cc 或 $CC）。
#   编译后运行测试:
#     BRIARLUA_HOST_NATIVE=<输出目录> ./gradlew :app:testDebugUnitTest
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:-$ROOT/native/host/build}"
if [ -z "$JAVA_HOME" ]; then
    JAVA_BIN="$(readlink -f "$(command -v java)" 2>/dev/null || true)"
    [ -n "$JAVA_BIN" ] || { echo "找不到 java，请设置 JAVA_HOME" >&2; exit 1; }
    JAVA_HOME="$(dirname "$(dirname "$JAVA_BIN")")"
fi
CC="${CC:-cc}"
mkdir -p "$OUT"
SRC=()
for f in "$ROOT"/native/lua/*.c; do
    case "$(basename "$f")" in
        lua.c|luac.c) ;; # 命令行解释器与编译器各带一个 main()，库不需要
        *) SRC+=("$f") ;;
    esac
done
"$CC" -std=c99 -O2 -fPIC -shared \
    -DLUA_DL_DLOPEN -D_DEFAULT_SOURCE -D_POSIX_C_SOURCE=200809L -D_GNU_SOURCE -include float.h \
    -DM_BIONIC_SET_HEAP_TAGGING_LEVEL=0 -DM_HEAP_TAGGING_LEVEL_NONE=0 \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    -I"$ROOT/native/luajava" -I"$ROOT/native/lua" -I"$ROOT/native/host/shim" \
    -o "$OUT/libluajava.so" \
    "$ROOT/native/luajava/luajava.c" "${SRC[@]}" -lm -ldl
echo "已生成 $OUT/libluajava.so"
