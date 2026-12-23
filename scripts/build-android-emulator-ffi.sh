#!/usr/bin/env bash
# Cross-compile libglass_ffi.so for an x86_64 Android emulator and place it in the repo's
# gitignored glass-core-ffi jniLibs dir plus :glass-design's androidTest-only jniLibs dir.
# Usage: bash scripts/build-android-emulator-ffi.sh [--debug|--release] [--platform 26] [--jni-dir DIR]
set -euo pipefail

PROFILE="debug"
MIN_API_LEVEL="26"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Repo convention (gitignored, matches scripts/build-android-ffi.sh): glass-core-ffi main jniLibs.
# This packages libglass_ffi.so into the library's target APK and the androidTest APK.
JNI_OUT="${GLASS_ANDROID_EMULATOR_JNI_DIR:-${ROOT}/android/glass-core-ffi/src/main/jniLibs}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --debug)
      PROFILE="debug"
      shift
      ;;
    --release)
      PROFILE="release"
      shift
      ;;
    --platform)
      MIN_API_LEVEL="$2"
      shift 2
      ;;
    --jni-dir)
      JNI_OUT="$2"
      shift 2
      ;;
    -h|--help)
      sed -n '2,4p' "${BASH_SOURCE[0]}"
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
done

# Find Android NDK (prefer explicit env, then highest installed version under SDK/ndk).
SDK_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "${SDK_HOME}" ]]; then
  for candidate in "${HOME}/Android/Sdk" "${LOCALAPPDATA:-}/Android/Sdk"; do
    if [[ -n "${candidate}" && -d "${candidate}" ]]; then
      SDK_HOME="${candidate}"
      break
    fi
  done
fi

NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "${NDK_HOME}" || ! -d "${NDK_HOME}" ]]; then
  if [[ -n "${SDK_HOME}" && -d "${SDK_HOME}/ndk" ]]; then
    NDK_HOME="$(ls -d "${SDK_HOME}"/ndk/*/ 2>/dev/null | sed 's#/$##' | sort -V | tail -n 1 || true)"
  fi
fi
if [[ -z "${NDK_HOME}" || ! -d "${NDK_HOME}" ]]; then
  echo "Android NDK not found. Set ANDROID_NDK_HOME or install an NDK under ANDROID_HOME/ndk." >&2
  exit 1
fi

case "$(uname -s)" in
  Linux*) PREBUILT_HOST="linux-x86_64" ;;
  Darwin*) PREBUILT_HOST="darwin-x86_64" ;;
  MINGW*|MSYS*|CYGWIN*) PREBUILT_HOST="windows-x86_64" ;;
  *) echo "Unsupported host OS: $(uname -s)" >&2; exit 1 ;;
esac
if [[ "$(uname -s)" == Darwin* && ! -d "${NDK_HOME}/toolchains/llvm/prebuilt/${PREBUILT_HOST}" ]]; then
  PREBUILT_HOST="darwin-arm64"
fi

PREBUILT="${NDK_HOME}/toolchains/llvm/prebuilt/${PREBUILT_HOST}"
CLANG="${PREBUILT}/bin/x86_64-linux-android${MIN_API_LEVEL}-clang"
AR_BIN="${PREBUILT}/bin/llvm-ar"
if [[ "${PREBUILT_HOST}" == "windows-x86_64" ]]; then
  if [[ -f "${CLANG}.cmd" ]]; then
    CLANG="${CLANG}.cmd"
  fi
  AR_BIN="${AR_BIN}.exe"
fi
if [[ ! -f "${CLANG}" ]]; then
  echo "NDK linker not found: ${CLANG}" >&2
  exit 1
fi

# Cargo/rustc on Windows need native (not MSYS) paths for linker and ar.
to_cargo_path() {
  if command -v cygpath >/dev/null 2>&1; then
    cygpath -m "$1"
  else
    printf '%s' "$1"
  fi
}
LINKER_PATH="$(to_cargo_path "${CLANG}")"
AR_PATH="$(to_cargo_path "${AR_BIN}")"

export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="${LINKER_PATH}"
export CARGO_TARGET_X86_64_LINUX_ANDROID_AR="${AR_PATH}"
CXX_CLANG="${PREBUILT}/bin/x86_64-linux-android${MIN_API_LEVEL}-clang++"
if [[ "${PREBUILT_HOST}" == "windows-x86_64" && -f "${CXX_CLANG}.cmd" ]]; then
  CXX_CLANG="${CXX_CLANG}.cmd"
fi
export CC_x86_64_linux_android="${LINKER_PATH}"
export CXX_x86_64_linux_android="$(to_cargo_path "${CXX_CLANG}")"
export AR_x86_64_linux_android="${AR_PATH}"

if command -v rustup >/dev/null 2>&1; then
  rustup target add x86_64-linux-android
fi

cd "${ROOT}"
CARGO_BUILD=(cargo build -p glass-ffi --target x86_64-linux-android)
if [[ "${PROFILE}" == "release" ]]; then
  CARGO_BUILD+=(--release)
fi

echo "Building glass-ffi (${PROFILE}, API ${MIN_API_LEVEL}, x86_64-linux-android)"
echo "  NDK:    ${NDK_HOME}"
echo "  linker: ${LINKER_PATH}"
"${CARGO_BUILD[@]}"

BUILT_SO="${ROOT}/target/x86_64-linux-android/${PROFILE}/libglass_ffi.so"
if [[ ! -f "${BUILT_SO}" ]]; then
  echo "Expected Android cdylib not found at ${BUILT_SO}" >&2
  exit 1
fi

DEST_DIR="${JNI_OUT}/x86_64"
mkdir -p "${DEST_DIR}"
cp -f "${BUILT_SO}" "${DEST_DIR}/libglass_ffi.so"
echo "Copied $(wc -c < "${DEST_DIR}/libglass_ffi.so") bytes -> ${DEST_DIR}/libglass_ffi.so"

# Also stage into glass-design's androidTest-only jniLibs (gitignored under build/) so the
# instrumentation APK itself carries lib/x86_64/libglass_ffi.so directly.
TEST_JNI_DEST="${ROOT}/android/glass-design/build/androidTest-jniLibs/x86_64"
mkdir -p "${TEST_JNI_DEST}"
cp -f "${BUILT_SO}" "${TEST_JNI_DEST}/libglass_ffi.so"
echo "Copied -> ${TEST_JNI_DEST}/libglass_ffi.so"
