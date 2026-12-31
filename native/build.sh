#!/bin/bash
# Builds libvoice.so: "host" for the tests on this computer, "android" for the phone (arm64). Run get.sh first.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); deps=$here/deps; out=$here/build/${1:-}; mkdir -p "$out"
case ${1:-} in
host)
  cc=gcc; cflags=(-I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux"); cm=(); libs=(-lm -lpthread -ldl)
  dest=$out; asr=$deps/tinyasr/target/release/libtinyasr.a
  (cd "$deps/tinyasr" && RUSTFLAGS="-C relocation-model=pic" cargo build -q --release --features c-api);;
android)
  ndk=${ANDROID_NDK_HOME:?"set it to the folder of the Android NDK r28c"}; cc=$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android31-clang
  cflags=(-s); cm=(-DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DCMAKE_C_FLAGS="-ffile-prefix-map=$deps=deps"); libs=(-lm -llog)
  dest=$here/../app/src/main/jniLibs/arm64-v8a; mkdir -p "$dest"; asr=$deps/tinyasr/target/aarch64-linux-android/release/libtinyasr.a
  root=(); [ ! -d "$deps/sysroot" ] || root=(--sysroot "$deps/sysroot")
  # Without the paths of this computer in the library.
  (cd "$deps/tinyasr" && RUSTFLAGS="${root[*]} --remap-path-prefix=$deps=deps --remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=cargo" cargo build -q --release --features c-api --target aarch64-linux-android);;
*) echo "host or android"; exit 1;;
esac
[ -f "$out/opus/libopus.a" ] || { cmake -S "$deps/opus-1.5.2" -B "$out/opus" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DOPUS_BUILD_PROGRAMS=OFF -DOPUS_BUILD_TESTING=OFF "${cm[@]}" >/dev/null && cmake --build "$out/opus" -j8 >/dev/null; }
$cc -O2 -shared -fPIC -fvisibility=hidden -Wall -Wno-attributes "${cflags[@]}" -I"$deps/opus-1.5.2/include" -I"$deps/tinyasr/include" "$here/voice.c" "$asr" "$out/opus/libopus.a" "${libs[@]}" -Wl,--gc-sections -Wl,--no-undefined -o "$dest/libvoice.so"
ls -l "$dest/libvoice.so"
