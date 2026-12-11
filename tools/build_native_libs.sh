#!/usr/bin/env bash
# Rebuilds the prebuilt native libraries of the modern flavor from app/src/main/cpp and copies them to app/src/modern/jniLibs.
# Gradle does NOT compile native code: every C/C++ change is only shipped after this script ran.
#   libvulkan_renderer.so  (tools/native-renderer CMake, as documented since v0.1.113)
#   libwinlator.so         (drawable.c, sysvshared_memory.c, vulkan_version.c)
#   libxconnectorpatch.so  (xconnectorpatch.c)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${WOW_SDK:-$HOME/.local/share/wow-build-tools/sdk}"
NDK="$SDK/ndk/27.3.13750724"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$BIN/aarch64-linux-android28-clang"
OUT="${1:-$(mktemp -d)}"
DEST="$ROOT/app/src/modern/jniLibs/arm64-v8a"
CPP="$ROOT/app/src/main/cpp"
mkdir -p "$OUT"

export PATH="$SDK/cmake/3.22.1/bin:$PATH"
rm -rf "$OUT/vr-build"
cmake -S "$ROOT/tools/native-renderer" -B "$OUT/vr-build" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-28 -DCMAKE_BUILD_TYPE=Release >"$OUT/vr-cfg.log"
ninja -C "$OUT/vr-build" vulkan_renderer >"$OUT/vr-build.log"
cp "$OUT/vr-build/libvulkan_renderer.so" "$OUT/libvulkan_renderer.so"
"$BIN/llvm-strip" --strip-unneeded "$OUT/libvulkan_renderer.so"

"$CC" -shared -fPIC -O2 -Wall -Wno-unused-function -Wimplicit-function-declaration \
  -Wl,-z,max-page-size=16384 -Wl,-soname,libwinlator.so -s \
  "$CPP/winlator/drawable.c" "$CPP/winlator/sysvshared_memory.c" "$CPP/winlator/vulkan_version.c" \
  -llog -landroid -ljnigraphics -ldl -o "$OUT/libwinlator.so"

"$CC" -shared -fPIC -O2 -Wall -Wno-unused-function -Wl,-z,max-page-size=16384 -s \
  "$CPP/xconnectorpatch/xconnectorpatch.c" -llog -ldl -o "$OUT/libxconnectorpatch.so"

# The exec shim Wine preloads (replaces GameNative's closed libredirect-bionic-wx-minimal.so); host tests: tools/wowexec-tests/run.py
"$CC" -shared -fPIC -O2 -Wall -Werror -Wl,-z,max-page-size=16384 -s \
  "$CPP/wowexec/wow_exec.c" -llog -ldl -o "$OUT/libwowexec.so"

# The DNS shim preloaded into every Wine launch (getaddrinfo AI_V4MAPPED, gethostname/gethostbyname with GAMENATIVE_HOSTNAME;
# from jaredgei/wow-forever-android 248d8d2 + 17c46d5). It ships from app/src/main/jniLibs; host tests: tools/dns-shim-tests/run.py
# --exclude-libs keeps the compiler runtime's symbols (__emutls_get_address) private: a preloaded library must export only the
# functions it means to interpose.
"$CC" -shared -fPIC -O2 -Wall -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL -s \
  "$CPP/gamenative_dns_v4mapped.c" -ldl -o "$OUT/libgamenative_dns_v4mapped.so"
install -m 0755 "$OUT/libgamenative_dns_v4mapped.so" "$ROOT/app/src/main/jniLibs/arm64-v8a/libgamenative_dns_v4mapped.so"

# 1.3.4: KGSL performance counters for the HUD and diagnostics (GPU clock where the sysfs clock is denied, Adreno 850).
"$CC" -shared -fPIC -O2 -Wall -Werror -Wl,-z,max-page-size=16384 -s \
  "$CPP/kgslcounters/kgsl_counters.c" -o "$OUT/libwow_kgsl_counters.so"
install -m 0755 "$OUT/libwow_kgsl_counters.so" "$ROOT/app/src/main/jniLibs/arm64-v8a/libwow_kgsl_counters.so"

for lib in libvulkan_renderer libwinlator libxconnectorpatch libwowexec; do
  install -m 0755 "$OUT/$lib.so" "$DEST/$lib.so"
  echo "installed $DEST/$lib.so ($(stat -c %s "$DEST/$lib.so") bytes)"
done
