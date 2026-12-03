#!/usr/bin/env bash
# 打正式版 APK（不带演示数据），输出 dist/Biandan-<版本>.apk 和 .sha256。
#
# 签名密钥：~/.biandan-android/release.jks（可用 BIANDAN_KS_FILE 改），别名 biandan。
# 密码：钥匙串里的 biandan-android-release（账户 release），只在打包时读进环境变量，不写进文件。
# 以后每个版本都必须用同一把密钥签名，release.jks 和密码请另外备份，丢了用户只能卸载重装。
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
die() { echo "✗ $*" >&2; exit 1; }

export BIANDAN_KS_FILE="${BIANDAN_KS_FILE:-$HOME/.biandan-android/release.jks}"
[ -f "${BIANDAN_KS_FILE}" ] || die "找不到签名密钥 ${BIANDAN_KS_FILE}"
BIANDAN_KS_PW="$(security find-generic-password -s biandan-android-release -a release -w)" || die "钥匙串里没有 biandan-android-release"
export BIANDAN_KS_PW

./gradlew --no-parallel test assembleRelease "$@"

APK=app/build/outputs/apk/release/app-release.apk
[ -f "${APK}" ] || die "没有生成已签名的 ${APK}"
BT="$(ls -d "${ANDROID_HOME}"/build-tools/*/ | sort -V | tail -1)"
echo "==> 签名校验"
CERTS="$("${BT}apksigner" verify --print-certs "${APK}")" || die "签名校验没通过"
echo "${CERTS}" | grep -E 'certificate (DN|SHA-256 digest)' || die "校验结果里没有证书信息"
echo "==> 包信息"
"${BT}aapt2" dump badging "${APK}" | grep -E "^package:|^sdkVersion|application-debuggable" || true

V="$(grep -oE 'versionName = "[^"]+"' app/build.gradle.kts | cut -d'"' -f2)"
[ -n "${V}" ] || die "读不到 versionName"
mkdir -p dist
cp "${APK}" "dist/Biandan-${V}.apk"
(cd dist && shasum -a 256 "Biandan-${V}.apk" > "Biandan-${V}.apk.sha256")
echo "==> 已生成 dist/Biandan-${V}.apk（$(du -h "dist/Biandan-${V}.apk" | cut -f1)）"
cat "dist/Biandan-${V}.apk.sha256"
