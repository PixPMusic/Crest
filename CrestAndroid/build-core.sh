#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail
cd "$(dirname "$0")"
output=$1
ndk=$2
case "$(uname)" in
    Linux) host=linux-x86_64 ;;
    Darwin) host=darwin-x86_64 ;;
    *) echo 'Use Linux or macOS to build the Android libraries.' >&2; exit 1 ;;
esac
bin="$ndk/toolchains/llvm/prebuilt/$host/bin"
export PATH="$bin:$PATH"
project=../CrestCore/src/CrestCore.Android
for abi in arm64-v8a x86_64; do
    case "$abi" in
        arm64-v8a) arch=arm64; target=aarch64 ;;
        x86_64) arch=x64; target=x86_64 ;;
    esac
    compiler="$bin/$target-linux-android28-clang"
    dir="$output/$abi"
    mkdir -p "$dir"
    dotnet publish "$project" -c Release -r "linux-bionic-$arch" \
        -p:PublishAotUsingRuntimePack=true -p:UseSharedCompilation=false \
        -p:CppCompilerAndLinker="$compiler" -p:ObjCopyName="$bin/llvm-objcopy" -p:StripSymbols=false
    "$bin/llvm-strip" --strip-unneeded -o "$dir/libcrestcore.so" \
        "$project/bin/Release/net10.0/linux-bionic-$arch/publish/libcrestcore.so"
    "$compiler" -fPIC -shared -std=c11 -Wall -Werror -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
        -o "$dir/libcrest_jni.so" app/src/main/cpp/crest_jni.c -L"$dir" -lcrestcore
done
