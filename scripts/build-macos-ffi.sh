#!/usr/bin/env bash
set -euo pipefail

# Build Rust `glass-ffi` for macOS (universal arm64 + x86_64),
# regenerate UniFFI Swift bindings, package libglass_ffi.a (and optional XCFramework),
# and build + test the SwiftPM package under macos/.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MACOS_DIR="$ROOT/macos"
VENDOR_DIR="$MACOS_DIR/Vendor"
GENERATED_DIR="$MACOS_DIR/Sources/GlassCore/Generated"
FFI_INCLUDE_DIR="$MACOS_DIR/Sources/GlassCoreFFI/include"

PROFILE="release"
HOST_ONLY=0
SKIP_SWIFT=0
SKIP_TESTS=0
BUILD_XCFRAMEWORK=1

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
    --host-only)
      HOST_ONLY=1
      shift
      ;;
    --skip-swift)
      SKIP_SWIFT=1
      shift
      ;;
    --skip-tests)
      SKIP_TESTS=1
      shift
      ;;
    --no-xcframework)
      BUILD_XCFRAMEWORK=0
      shift
      ;;
    -h|--help)
      cat <<'EOF'
Usage: scripts/build-macos-ffi.sh [options]

Options:
  --release         Build Rust FFI in release mode (default)
  --debug           Build Rust FFI in debug mode
  --host-only       Build only the current macOS host architecture
  --skip-swift      Skip `swift build` and `swift test`
  --skip-tests      Run `swift build` but skip `swift test`
  --no-xcframework  Skip optional GlassCoreFFI.xcframework generation
EOF
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
done

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "error: scripts/build-macos-ffi.sh must be run on macOS (Darwin)." >&2
  exit 1
fi

CARGO_PROFILE_ARGS=()
if [[ "$PROFILE" == "release" ]]; then
  CARGO_PROFILE_ARGS+=(--release)
fi

HOST_ARCH="$(uname -m)"
if [[ "$HOST_ARCH" == "arm64" ]]; then
  HOST_TARGET="aarch64-apple-darwin"
else
  HOST_TARGET="x86_64-apple-darwin"
fi

TARGETS=()
if [[ "$HOST_ONLY" -eq 1 ]]; then
  TARGETS=("$HOST_TARGET")
else
  TARGETS=("aarch64-apple-darwin" "x86_64-apple-darwin")
fi

ensure_rust_target() {
  local target="$1"
  if command -v rustup >/dev/null 2>&1; then
    if ! rustup target list --installed | grep -qx "$target"; then
      echo "==> Installing Rust target $target"
      rustup target add "$target"
    fi
  fi
}

echo "==> Building glass-ffi ($PROFILE) for: ${TARGETS[*]}"
for target in "${TARGETS[@]}"; do
  ensure_rust_target "$target"
  cargo build \
    --manifest-path "$ROOT/Cargo.toml" \
    -p glass-ffi \
    ${CARGO_PROFILE_ARGS[@]+"${CARGO_PROFILE_ARGS[@]}"} \
    --target "$target"
done

mkdir -p "$VENDOR_DIR" "$GENERATED_DIR" "$FFI_INCLUDE_DIR"

HOST_DYLIB="$ROOT/target/$HOST_TARGET/$PROFILE/libglass_ffi.dylib"
if [[ ! -f "$HOST_DYLIB" ]]; then
  echo "error: expected dylib not found at $HOST_DYLIB" >&2
  exit 1
fi

if [[ "$HOST_ONLY" -eq 1 ]]; then
  cp "$ROOT/target/$HOST_TARGET/$PROFILE/libglass_ffi.a" "$VENDOR_DIR/libglass_ffi.a"
else
  ARM_LIB="$ROOT/target/aarch64-apple-darwin/$PROFILE/libglass_ffi.a"
  X64_LIB="$ROOT/target/x86_64-apple-darwin/$PROFILE/libglass_ffi.a"
  echo "==> Creating universal static library at $VENDOR_DIR/libglass_ffi.a"
  lipo -create "$ARM_LIB" "$X64_LIB" -output "$VENDOR_DIR/libglass_ffi.a"
fi

TMP_BINDINGS="$(mktemp -d)"
trap 'rm -rf "$TMP_BINDINGS"' EXIT

echo "==> Generating Swift UniFFI bindings"
cargo run \
  --manifest-path "$ROOT/Cargo.toml" \
  -p glass-ffi \
  --features cli \
  --bin uniffi-bindgen -- \
  generate \
  --library "$HOST_DYLIB" \
  --language swift \
  --config "$ROOT/crates/glass-ffi/uniffi.toml" \
  --out-dir "$TMP_BINDINGS" \
  --no-format

cp "$TMP_BINDINGS/GlassCore.swift" "$GENERATED_DIR/GlassCore.swift"
cp "$TMP_BINDINGS/GlassCoreFFI.h" "$FFI_INCLUDE_DIR/GlassCoreFFI.h"
cp "$TMP_BINDINGS/GlassCoreFFI.modulemap" "$FFI_INCLUDE_DIR/module.modulemap"

if [[ "$BUILD_XCFRAMEWORK" -eq 1 ]] && command -v xcodebuild >/dev/null 2>&1; then
  XCFW_PATH="$VENDOR_DIR/GlassCoreFFI.xcframework"
  rm -rf "$XCFW_PATH"
  echo "==> Creating XCFramework at $XCFW_PATH"
  xcodebuild -create-xcframework \
    -library "$VENDOR_DIR/libglass_ffi.a" \
    -headers "$FFI_INCLUDE_DIR" \
    -output "$XCFW_PATH" >/dev/null
fi

if [[ "$SKIP_SWIFT" -eq 0 ]]; then
  echo "==> Building macOS Swift package"
  swift build --package-path "$MACOS_DIR"

  if [[ "$SKIP_TESTS" -eq 0 ]]; then
    echo "==> Running GlassDesignTests"
    swift test --package-path "$MACOS_DIR"
  fi
fi

echo "==> Done."
