#!/usr/bin/env bash
set -euo pipefail

# Cross-compile native/rinha-jni into module/jniLibs/arm64-v8a/librinha.so
# Works on Linux and macOS (including GitHub Actions runners).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
PROFILE="release"
if [[ "${1:-}" == "--debug" ]]; then
  PROFILE="debug"
fi

NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "${NDK_DIR}" ]]; then
  SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${REPO_ROOT}/.android-sdk}}"
  if [[ -d "${SDK_ROOT}/ndk" ]]; then
    NDK_DIR="$(ls -d "${SDK_ROOT}/ndk/"* 2>/dev/null | sort -V | tail -n 1 || true)"
  fi
fi

if [[ -z "${NDK_DIR}" || ! -d "${NDK_DIR}" ]]; then
  echo "Error: Android NDK not found. Set ANDROID_NDK_HOME or install NDK under ANDROID_HOME/ndk." >&2
  exit 1
fi

HOST_OS="$(uname -s)"
case "${HOST_OS}" in
  Linux*)  PREBUILT="linux-x86_64" ;;
  Darwin*) PREBUILT="darwin-x86_64" ;;
  *)
    echo "Unsupported host OS for build-native.sh: ${HOST_OS} (use tools/module-dev.ps1 on Windows)" >&2
    exit 1
    ;;
esac

TOOLCHAIN_BIN="${NDK_DIR}/toolchains/llvm/prebuilt/${PREBUILT}/bin"
CLANG="${TOOLCHAIN_BIN}/aarch64-linux-android26-clang"
LLVM_STRIP="${TOOLCHAIN_BIN}/llvm-strip"

if [[ ! -x "${CLANG}" ]]; then
  echo "Error: NDK clang not found at ${CLANG}" >&2
  exit 1
fi

export CC_aarch64_linux_android="${CLANG}"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="${CLANG}"

CARGO_ARGS=(build --manifest-path "${REPO_ROOT}/native/Cargo.toml" -p rinha-jni --target aarch64-linux-android --lib)
if [[ "${PROFILE}" == "release" ]]; then
  CARGO_ARGS+=(--release)
fi

cargo "${CARGO_ARGS[@]}"

BUILT_SO="${REPO_ROOT}/native/target/aarch64-linux-android/${PROFILE}/librinha.so"
OUT_SO="${REPO_ROOT}/module/jniLibs/arm64-v8a/librinha.so"
mkdir -p "$(dirname "${OUT_SO}")"
cp "${BUILT_SO}" "${OUT_SO}"

if [[ "${PROFILE}" == "release" && -x "${LLVM_STRIP}" ]]; then
  "${LLVM_STRIP}" --strip-unneeded "${OUT_SO}"
fi

echo "Built native JNI library: ${OUT_SO} ($(wc -c < "${OUT_SO}") bytes)"
