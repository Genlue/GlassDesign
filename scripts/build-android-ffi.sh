#!/usr/bin/env bash
set -euo pipefail

PROFILE="release"
MIN_API_LEVEL="26"
SKIP_JNI_LIBS=0
SKIP_BINDGEN=0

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
    --skip-jni-libs)
      SKIP_JNI_LIBS=1
      shift
      ;;
    --skip-bindgen)
      SKIP_BINDGEN=1
      shift
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
done

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_OUT="${ROOT}/android/glass-core-ffi/src/main/jniLibs"
KOTLIN_OUT="${ROOT}/android/glass-core-ffi/src/main/kotlin"
UNIFFI_CONFIG="${ROOT}/crates/glass-ffi/uniffi.toml"
TARGET_DIR="${ROOT}/target"

CARGO_FLAGS=(-p glass-ffi)
if [[ "${PROFILE}" == "release" ]]; then
  CARGO_FLAGS+=(--release)
fi

cd "${ROOT}"

if [[ "${SKIP_JNI_LIBS}" -eq 0 ]]; then
  if ! command -v cargo-ndk >/dev/null 2>&1; then
    echo "cargo-ndk is required on PATH. Install via: cargo install cargo-ndk" >&2
    exit 1
  fi
  mkdir -p "${JNI_OUT}"
  echo "Building Android JNI libs (${PROFILE}, API ${MIN_API_LEVEL}) -> ${JNI_OUT}"
  cargo ndk \
    -t arm64-v8a \
    -t armeabi-v7a \
    -t x86_64 \
    -P "${MIN_API_LEVEL}" \
    -o "${JNI_OUT}" \
    build "${CARGO_FLAGS[@]}"
fi

if [[ "${SKIP_BINDGEN}" -eq 0 ]]; then
  echo "Building host glass-ffi cdylib for UniFFI metadata..."
  cargo build "${CARGO_FLAGS[@]}" --target-dir "${TARGET_DIR}"

  UNAME_S="$(uname -s)"
  case "${UNAME_S}" in
    Darwin*)
      HOST_LIB="${TARGET_DIR}/${PROFILE}/libglass_ffi.dylib"
      ;;
    MINGW*|MSYS*|CYGWIN*)
      HOST_LIB="${TARGET_DIR}/${PROFILE}/glass_ffi.dll"
      ;;
    *)
      HOST_LIB="${TARGET_DIR}/${PROFILE}/libglass_ffi.so"
      ;;
  esac

  if [[ ! -f "${HOST_LIB}" ]]; then
    echo "Expected host cdylib not found at ${HOST_LIB}" >&2
    exit 1
  fi

  mkdir -p "${KOTLIN_OUT}"
  echo "Regenerating UniFFI Kotlin bindings -> ${KOTLIN_OUT}"
  cargo run -p glass-ffi --features cli --bin uniffi-bindgen -- \
    generate \
    --library "${HOST_LIB}" \
    --crate glass_ffi \
    --language kotlin \
    --config "${UNIFFI_CONFIG}" \
    --out-dir "${KOTLIN_OUT}" \
    --no-format
fi

echo "Android FFI build complete."
