#!/bin/bash
# Downloads what build.sh needs into native/deps and the speech models into the app. Every download is checked.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); deps=$here/deps; assets=$here/../app/src/main/assets; mkdir -p "$deps" "$assets"; cd "$deps"
check() { echo "$1  $2" | sha256sum -c --quiet -; }

# TinyASR: the source and three of its models, not the other languages.
commit=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
if [ ! -f tinyasr/Cargo.toml ]; then
  rm -rf tinyasr; git clone -q --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr tinyasr
  git -C tinyasr sparse-checkout set --no-cone /Cargo.toml /Cargo.lock /LICENSE /README.md /src/ /include/ /models/en-ru-uk.tzf.gz /models/silero_vad.onnx.gz /models/tinylid.bin.gz
  git -C tinyasr checkout -q $commit
fi
for m in en-ru-uk.tzf silero_vad.onnx tinylid.bin; do gunzip -c "tinyasr/models/$m.gz" > "$assets/$m"; done
check 78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69 "$assets/en-ru-uk.tzf"
check f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31 "$assets/silero_vad.onnx"
check fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc "$assets/tinylid.bin"

# Opus
if [ ! -d opus-1.5.2 ]; then
  curl -fsSLO https://downloads.xiph.org/releases/opus/opus-1.5.2.tar.gz
  check 65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1 opus-1.5.2.tar.gz
  tar xzf opus-1.5.2.tar.gz
fi

# Rust's library for Android, for the version of Rust on this computer. Not needed when rustup has it already.
if [ ! -d "$(rustc --print sysroot)/lib/rustlib/aarch64-linux-android" ] && [ ! -d sysroot ]; then
  version=$(rustc --version | cut -d' ' -f2); name=rust-std-$version-aarch64-linux-android
  curl -fsSLO "https://static.rust-lang.org/dist/$name.tar.xz"; curl -fsSLO "https://static.rust-lang.org/dist/$name.tar.xz.sha256"
  sha256sum -c --quiet "$name.tar.xz.sha256"; tar xJf "$name.tar.xz"
  # Rust's own files with the library for Android beside them.
  own=$(rustc --print sysroot); mkdir -p sysroot/lib/rustlib
  for f in "$own"/lib/*; do [ "$(basename "$f")" = rustlib ] || ln -s "$f" sysroot/lib/; done
  ln -s "$own"/lib/rustlib/*-linux-gnu sysroot/lib/rustlib/
  ln -s "$deps/$name/rust-std-aarch64-linux-android/lib/rustlib/aarch64-linux-android" sysroot/lib/rustlib/
fi
echo "Ready. Next: native/build.sh host, native/build.sh android"
