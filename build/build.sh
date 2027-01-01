#!/bin/sh
set -eu
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$SCRIPT_DIR/common.sh"
PLATFORM=${TARGET_PLATFORM:-linux/arm64}
VERSION=${RELEASE_VERSION:-0.1.0}
OUTPUT_ROOT=${OUTPUT_DIR:-$SCRIPT_DIR/.artifacts/component-workspace}
while [ "$#" -gt 0 ]; do case "$1" in --platform) PLATFORM=$2; shift 2 ;; --version) VERSION=$2; shift 2 ;; --output-dir) OUTPUT_ROOT=$2; shift 2 ;; --help|-h) log INFO "usage: $0 [--platform platform] [--version version] [--output-dir workspace]"; exit 0 ;; *) log ERROR "Unknown argument: $1"; exit 2 ;; esac; done
platform_suffix "$PLATFORM" >/dev/null
require_command mvn
OUTPUT="$OUTPUT_ROOT/employee"
rm -rf "$OUTPUT"
mkdir -p "$OUTPUT"
log INFO "Building Java employee service for $PLATFORM"
(cd "$COMPONENT_ROOT" && mvn -B -ntp clean verify)
cp "$COMPONENT_ROOT"/target/employee-management-service.jar "$OUTPUT/employee-management-service.jar"
log SUCCESS "Java employee component build complete: $OUTPUT"
