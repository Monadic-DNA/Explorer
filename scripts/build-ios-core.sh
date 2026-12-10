#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export PATH="${HOME}/.cargo/bin:${PATH}"
export CARGO_TARGET_DIR="${ROOT}/target"

if ! command -v cargo >/dev/null 2>&1; then
  printf 'Rust Cargo is required to build the iOS core. Install Rust and ensure cargo is available in ~/.cargo/bin.\n' >&2
  exit 1
fi

SDK_NAME="${SDK_NAME:-}"
ARCHS="${ARCHS:-${CURRENT_ARCH:-$(uname -m)}}"

case "${SDK_NAME}" in
  iphoneos*)
    targets=(aarch64-apple-ios)
    ;;
  iphonesimulator*)
    targets=()
    for arch in ${ARCHS}; do
      case "${arch}" in
        arm64|aarch64) target=aarch64-apple-ios-sim ;;
        x86_64) target=x86_64-apple-ios ;;
        *) printf 'Unsupported iOS Simulator architecture: %s\n' "${arch}" >&2; exit 1 ;;
      esac
      if [[ ! " ${targets[*]-} " == *" ${target} "* ]]; then
        targets+=("${target}")
      fi
    done
    ;;
  *)
    printf 'Unsupported iOS SDK: %s\n' "${SDK_NAME}" >&2
    exit 1
    ;;
esac

for target in "${targets[@]}"; do
  cargo build --locked --release -p explorer-core --features ffi --target "${target}"
done