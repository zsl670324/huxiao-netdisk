#!/usr/bin/env bash
# 虎啸网盘正式签名构建（GitHub Actions 用）
# 环境变量: KEYSTORE_BASE64 / KEYSTORE_STOREPASSWORD / KEYSTORE_KEYALIAS / KEYSTORE_KEYPASSWORD
set -euo pipefail
cd "$(dirname "$0")"
test -n "${KEYSTORE_BASE64:-}"
mkdir -p keystore dist
echo "$KEYSTORE_BASE64" | base64 -d > keystore/release.jks
cat >> netdisk-app/app/build.gradle <<'GRADLE'

android {
    signingConfigs {
        release {
            storeFile file("$rootDir/../keystore/release.jks")
            storePassword System.getenv("KEYSTORE_STOREPASSWORD")
            keyAlias System.getenv("KEYSTORE_KEYALIAS")
            keyPassword System.getenv("KEYSTORE_KEYPASSWORD")
        }
    }
    buildTypes {
        release { signingConfig signingConfigs.release }
    }
}
GRADLE
cd netdisk-app
rm -f local.properties
if [ -f ./gradlew ]; then chmod +x ./gradlew; GRADLE=./gradlew; else GRADLE=gradle; fi
"$GRADLE" assembleRelease --stacktrace
cd ..
APK="$(find netdisk-app/app/build/outputs/apk/release -name '*.apk' ! -name '*unsigned*' | head -n 1)"
test -n "$APK"
APKSIGNER="$(find "${ANDROID_SDK_ROOT:-$ANDROID_HOME}/build-tools" -name apksigner -type f | sort | tail -n 1)"
"$APKSIGNER" verify --print-certs "$APK" | head -5
VER="$(grep -oE 'versionName "[^"]+"' netdisk-app/app/build.gradle | head -1 | cut -d'"' -f2)"
cp "$APK" "dist/huxiao-netdisk-v${VER}.apk"
cp "$APK" dist/huxiao-netdisk.apk
cd dist && sha256sum * > SHA256SUMS.txt && cat SHA256SUMS.txt && ls -lh
