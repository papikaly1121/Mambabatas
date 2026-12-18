#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# TRP Shield - Native VPN Libraries Builder (arm64-v8a & armeabi-v7a)
# Builds and stages:
#   1. libhev-socks5-tunnel.so  (heiher/hev-socks5-tunnel TUN2SOCKS)
#   2. libv2ray.aar             (2dust/AndroidLibXrayLite via gomobile)
#   3. libdnstt.so              (dnstt-client SlowDNS binary)
#   4. libhysteria.so           (apernet/hysteria v2 binary)
#   5. ics-openvpn module       (schwabe/ics-openvpn: libopenvpn.so / libovpnexec.so)
#
# Requirements:
#   - ANDROID_SDK_ROOT & ANDROID_NDK_HOME (r26+ / r29+)
#   - Go 1.22+ with `gomobile` (`go install golang.org/x/mobile/cmd/gomobile@latest`)
#   - git, make, clang, cmake
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUILD_DIR="$ROOT_DIR/.native_build"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
LIBS_DIR="$ROOT_DIR/app/libs"

: "${ANDROID_SDK_ROOT:?Please export ANDROID_SDK_ROOT}"
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  ANDROID_NDK_HOME="$(ls -d "$ANDROID_SDK_ROOT/ndk/"* 2>/dev/null | sort -V | tail -n1 || true)"
fi
: "${ANDROID_NDK_HOME:?Please export ANDROID_NDK_HOME or install NDK via SDK Manager}"

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
if [[ ! -d "$TOOLCHAIN" ]]; then
  TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/darwin-x86_64"
fi

API_LEVEL=24
mkdir -p "$BUILD_DIR" "$JNI_DIR/arm64-v8a" "$JNI_DIR/armeabi-v7a" "$LIBS_DIR"

echo "==> Using NDK: $ANDROID_NDK_HOME"

# ------------------------------------------------------------------------------
# 1. Build libhev-socks5-tunnel.so (hev-socks5-tunnel)
# ------------------------------------------------------------------------------
echo "==> [1/5] Building libhev-socks5-tunnel.so..."
if [[ ! -d "$BUILD_DIR/hev-socks5-tunnel" ]]; then
  git clone --depth 1 --recurse-submodules https://github.com/heiher/hev-socks5-tunnel.git "$BUILD_DIR/hev-socks5-tunnel"
fi
pushd "$BUILD_DIR/hev-socks5-tunnel" >/dev/null
"$ANDROID_NDK_HOME/ndk-build" \
  NDK_PROJECT_PATH=. \
  APP_BUILD_SCRIPT=./Android.mk \
  NDK_APPLICATION_MK=./Application.mk \
  APP_ABI="arm64-v8a armeabi-v7a" \
  APP_PLATFORM="android-$API_LEVEL" \
  -j"$(nproc 2>/dev/null || echo 4)"
cp -f libs/arm64-v8a/libhev-socks5-tunnel.so "$JNI_DIR/arm64-v8a/"
cp -f libs/armeabi-v7a/libhev-socks5-tunnel.so "$JNI_DIR/armeabi-v7a/"
popd >/dev/null

# ------------------------------------------------------------------------------
# 2. Build libv2ray.aar (Xray-core / V2Ray AndroidLibXrayLite)
# ------------------------------------------------------------------------------
echo "==> [2/5] Building libv2ray.aar..."
if [[ ! -d "$BUILD_DIR/AndroidLibXrayLite" ]]; then
  git clone --depth 1 https://github.com/2dust/AndroidLibXrayLite.git "$BUILD_DIR/AndroidLibXrayLite"
fi
pushd "$BUILD_DIR/AndroidLibXrayLite" >/dev/null
gomobile init
go mod download
gomobile bind -v -androidapi "$API_LEVEL" -target="android/arm64,android/arm" -ldflags="-s -w" -o "$LIBS_DIR/libv2ray.aar" .
popd >/dev/null

# ------------------------------------------------------------------------------
# 3. Build libdnstt.so (SlowDNS client executable packaged as .so)
# ------------------------------------------------------------------------------
echo "==> [3/5] Building libdnstt.so..."
if [[ ! -d "$BUILD_DIR/dnstt" ]]; then
  git clone --depth 1 https://www.bamsoftware.com/git/dnstt.git "$BUILD_DIR/dnstt"
fi
pushd "$BUILD_DIR/dnstt/dnstt-client" >/dev/null
CGO_ENABLED=1 GOOS=android GOARCH=arm64 \
  CC="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang" \
  go build -trimpath -ldflags="-s -w" -o "$JNI_DIR/arm64-v8a/libdnstt.so" .
CGO_ENABLED=1 GOOS=android GOARCH=arm GOARM=7 \
  CC="$TOOLCHAIN/bin/armv7a-linux-androideabi${API_LEVEL}-clang" \
  go build -trimpath -ldflags="-s -w" -o "$JNI_DIR/armeabi-v7a/libdnstt.so" .
popd >/dev/null

# ------------------------------------------------------------------------------
# 4. Build libhysteria.so (Hysteria v2 QUIC/UDP client executable packaged as .so)
# ------------------------------------------------------------------------------
echo "==> [4/5] Building libhysteria.so..."
if [[ ! -d "$BUILD_DIR/hysteria" ]]; then
  git clone --depth 1 https://github.com/apernet/hysteria.git "$BUILD_DIR/hysteria"
fi
pushd "$BUILD_DIR/hysteria" >/dev/null
CGO_ENABLED=1 GOOS=android GOARCH=arm64 \
  CC="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang" \
  go build -trimpath -ldflags="-s -w" -o "$JNI_DIR/arm64-v8a/libhysteria.so" ./app
CGO_ENABLED=1 GOOS=android GOARCH=arm GOARM=7 \
  CC="$TOOLCHAIN/bin/armv7a-linux-androideabi${API_LEVEL}-clang" \
  go build -trimpath -ldflags="-s -w" -o "$JNI_DIR/armeabi-v7a/libhysteria.so" ./app
popd >/dev/null

# ------------------------------------------------------------------------------
# 5. Fetch & configure ics-openvpn module (libopenvpn.so / libovpnexec.so)
# ------------------------------------------------------------------------------
echo "==> [5/5] Staging schwabe/ics-openvpn module..."
if [[ ! -d "$ROOT_DIR/ics-openvpn" ]]; then
  git clone --recurse-submodules https://github.com/schwabe/ics-openvpn.git "$ROOT_DIR/ics-openvpn"
  pushd "$ROOT_DIR/ics-openvpn" >/dev/null
  git checkout 660901c
  git submodule update --init --recursive
  # Convert ics-openvpn/main from application plugin to Android library module for :app embedding
  sed -i 's/alias(libs.plugins.android.application)/id("com.android.library")/' main/build.gradle.kts || true
  sed -i '/applicationId/d' main/build.gradle.kts || true
  popd >/dev/null
fi

echo "==> Done! Native binaries staged in:"
ls -lh "$JNI_DIR/arm64-v8a" "$JNI_DIR/armeabi-v7a" "$LIBS_DIR"
echo "==> Next: run ./gradlew :app:assembleDebug to package everything into the APK."
