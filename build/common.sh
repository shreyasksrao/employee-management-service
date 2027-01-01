#!/bin/sh
set -eu
BUILD_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
COMPONENT_ROOT=$(CDPATH= cd -- "$BUILD_DIR/.." && pwd)
log() { level=$1; message=$2; color=''; reset=''; if [ "${OPS_LOG_COLOR:-auto}" = always ] || { [ "${OPS_LOG_COLOR:-auto}" = auto ] && [ -t 1 ]; }; then case "$level" in INFO) color='\033[36m' ;; SUCCESS) color='\033[32m' ;; WARN) color='\033[33m' ;; ERROR) color='\033[31m' ;; esac; reset='\033[0m'; fi; printf '%b%s [%s] %s%b\n' "$color" "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$level" "$message" "$reset"; }
require_command() { command -v "$1" >/dev/null 2>&1 || { log ERROR "Required command not found: $1"; exit 127; }; }
platform_suffix() { case "$1" in linux/arm64) printf '%s' arm64 ;; linux/amd64) printf '%s' amd64 ;; *) log ERROR "Unsupported platform: $1 (supported: linux/arm64, linux/amd64)"; return 2 ;; esac; }
