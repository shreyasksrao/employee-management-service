#!/bin/sh
set -eu
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$SCRIPT_DIR/common.sh"
PLATFORM=${TARGET_PLATFORM:-linux/arm64}; VERSION=${RELEASE_VERSION:-0.1.0}; INPUT_ROOT=${INPUT_DIR:-$SCRIPT_DIR/.artifacts/component-workspace}; OUTPUT_DIR=${PACKAGE_OUTPUT_DIR:-$SCRIPT_DIR/.artifacts/packages}
while [ "$#" -gt 0 ]; do case "$1" in --platform) PLATFORM=$2; shift 2 ;; --version) VERSION=$2; shift 2 ;; --input-dir) INPUT_ROOT=$2; shift 2 ;; --output-dir) OUTPUT_DIR=$2; shift 2 ;; --help|-h) log INFO "usage: $0 [--platform platform] [--version version] [--input-dir workspace] [--output-dir package-dir]"; exit 0 ;; *) log ERROR "Unknown argument: $1"; exit 2 ;; esac; done
[ -f "$INPUT_ROOT/employee/employee-management-service.jar" ] || { log ERROR "Missing employee service JAR"; exit 2; }
require_command tar
mkdir -p "$OUTPUT_DIR"
ARCHIVE="$OUTPUT_DIR/employee-management-$VERSION-$(platform_suffix "$PLATFORM").tar.gz"
rm -f "$ARCHIVE" "$ARCHIVE.sha256"
(cd "$INPUT_ROOT" && tar -czf "$ARCHIVE" employee)
if command -v sha256sum >/dev/null 2>&1; then
  (cd "$OUTPUT_DIR" && sha256sum "$(basename -- "$ARCHIVE")" > "$(basename -- "$ARCHIVE").sha256")
else
  (cd "$OUTPUT_DIR" && shasum -a 256 "$(basename -- "$ARCHIVE")" > "$(basename -- "$ARCHIVE").sha256")
fi
log SUCCESS "Employee component package created: $ARCHIVE"
