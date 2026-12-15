#!/usr/bin/env bash
# Gera o APK assinado: build/CLK-Remote-V6.apk
# Requisitos: JDK 17+, Android SDK (platform 36 + build-tools) e Gradle 8.11+.
set -euo pipefail
cd "$(dirname "$0")"
export CLK_KEYSTORE="${CLK_KEYSTORE:-$PWD/clk-release.jks}"
export CLK_STORE_PASS="${CLK_STORE_PASS:-clkremote}"
export CLK_KEY_PASS="${CLK_KEY_PASS:-clkremote}"
export CLK_KEY_ALIAS="${CLK_KEY_ALIAS:-clk}"
if [ ! -f "$CLK_KEYSTORE" ]; then
  keytool -genkeypair -v -keystore "$CLK_KEYSTORE" -alias "$CLK_KEY_ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$CLK_STORE_PASS" -keypass "$CLK_KEY_PASS" \
    -dname "CN=CLK Remote, O=CLK, C=BR"
fi
gradle --no-daemon :app:assembleRelease
mkdir -p build
cp app/build/outputs/apk/release/app-release.apk build/CLK-Remote-V6.apk
BT=$(ls -d "${ANDROID_HOME:-$ANDROID_SDK_ROOT}"/build-tools/* | sort -V | tail -1)
"$BT/apksigner" verify --verbose build/CLK-Remote-V6.apk
echo "APK pronto: build/CLK-Remote-V6.apk"
