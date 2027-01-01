#!/bin/sh
set -eu
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$SCRIPT_DIR/common.sh"
PLATFORM=${DOCKER_PLATFORM:-linux/arm64}
VERSION=${RELEASE_VERSION:-0.1.0}
BUILD_ROOT=${BUILD_DIR:-$SCRIPT_DIR/.artifacts/component-workspace}
JAVA_IMAGE=${JAVA_IMAGE:-eclipse-temurin:21-jre}

usage() {
  log INFO "usage: $0 [--platform platform] [--version version] [--build-dir workspace] [--java-image image]"
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    --platform)
      [ "$#" -ge 2 ] || { log ERROR "--platform requires a value"; exit 2; }
      PLATFORM=$2
      shift 2
      ;;
    --version)
      [ "$#" -ge 2 ] || { log ERROR "--version requires a value"; exit 2; }
      VERSION=$2
      shift 2
      ;;
    --build-dir)
      [ "$#" -ge 2 ] || { log ERROR "--build-dir requires a path"; exit 2; }
      BUILD_ROOT=$2
      shift 2
      ;;
    --java-image)
      [ "$#" -ge 2 ] || { log ERROR "--java-image requires an image reference"; exit 2; }
      JAVA_IMAGE=$2
      shift 2
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      log ERROR "Unknown argument: $1"
      usage
      exit 2
      ;;
  esac
done

platform_suffix "$PLATFORM" >/dev/null
require_command docker
[ -f "$BUILD_ROOT/employee/employee-management-service.jar" ] || { log ERROR "Missing employee service artifact in $BUILD_ROOT/employee"; exit 2; }
docker buildx build \
  --platform "$PLATFORM" \
  --build-arg "JAVA_IMAGE=$JAVA_IMAGE" \
  --build-arg "RELEASE_VERSION=$VERSION" \
  --build-arg APP_JAR=employee-management-service.jar \
  --load \
  --tag "suite-employee:$VERSION" \
  --file "$COMPONENT_ROOT/Dockerfile" \
  "$BUILD_ROOT/employee"
log SUCCESS "Employee image ready: suite-employee:$VERSION"
