#!/usr/bin/env bash
# Build the pinned upstream encoder from source, then dynamically link our JNI bridge.
set -euo pipefail
repo="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_HOME:?}/ndk/28.2.13676358"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
work="${RUNNER_TEMP:-/tmp}/vidlode-lame-3.100"
out="$repo/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$work" "$out" "$repo/app/src/main/assets/licenses"
archive="$work/lame-3.100.tar.gz"
hash=ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e
if ! curl --fail --location --retry 2 --max-time 60 -o "$archive" https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz || ! echo "$hash  $archive" | sha256sum -c -; then
  curl --fail --location --retry 2 --max-time 60 -o "$archive" https://downloads.sourceforge.net/lame/lame-3.100.tar.gz
  echo "$hash  $archive" | sha256sum -c -
fi
tar -xzf "$archive" -C "$work"
cd "$work/lame-3.100"
export CC="$toolchain/aarch64-linux-android29-clang"
export AR="$toolchain/llvm-ar" RANLIB="$toolchain/llvm-ranlib" STRIP="$toolchain/llvm-strip"
export CFLAGS="-O2 -fPIC -Wno-error=implicit-function-declaration -Wno-error=incompatible-function-pointer-types"
./configure --host=aarch64-linux-android --disable-frontend --disable-decoder --disable-shared --enable-static --with-pic
make -j2 -C libmp3lame
# Separate LGPL shared object: replaceable independently of the JNI bridge.
"$CC" -shared -Wl,-soname,libmp3lame.so -Wl,-z,max-page-size=16384 -Wl,--whole-archive libmp3lame/.libs/libmp3lame.a -Wl,--no-whole-archive -lm -o "$out/libmp3lame.so"
"$CC" -shared -O2 -fPIC -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Iinclude "$repo/app/src/main/cpp/vidlode_mp3.c" -L"$out" -lmp3lame -o "$out/libvidlode_mp3.so"
cp COPYING "$repo/app/src/main/assets/licenses/lame-LGPL.txt"
# Corresponding source, wrapper, license and exact build script accompany the artifact.
mkdir -p "$repo/release-source"
cp "$archive" "$repo/release-source/"
cp COPYING "$repo/release-source/LAME-COPYING.txt"
cp "$repo/app/src/main/cpp/vidlode_mp3.c" "$repo/release-source/"
cp "$repo/scripts/build-mp3.sh" "$repo/release-source/"
"$toolchain/llvm-readelf" -d "$out/libvidlode_mp3.so" | grep -F 'libmp3lame.so'
"$toolchain/llvm-readelf" -l "$out/libmp3lame.so"
