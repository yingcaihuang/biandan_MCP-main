#!/bin/bash
# 下载 ip2region 离线 IP 归属地库到 Vendor/ip2region/（已被 git 忽略，打包时由 build_app.sh 放进 App）。
# 固定在某个提交，下载后校验 SHA-256；已有且校验通过就不再下载。
#
# 用法（在 BiandanMac 目录）：Tools/fetch_ip2region.sh
#   IP2REGION_SRC=<本地 ip2region 仓库目录>  从本地拷贝，不联网（文件同样要通过校验）
#   IP2REGION_BASE_URL=<镜像地址>            换下载源，地址下面要有 data/ip2region_v4.xdb 等
# 升级数据：改下面的 COMMIT 和两个 SHA-256。
# ip2region：https://github.com/lionsoul2014/ip2region ，Apache-2.0 / MIT 双许可。
set -euo pipefail

HERE="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$HERE/Vendor/ip2region"
COMMIT="ac864b6e19012e68cbd45c7f6bdfb4a69898d78c"
BASE="${IP2REGION_BASE_URL:-https://raw.githubusercontent.com/lionsoul2014/ip2region/$COMMIT}"
BASE="${BASE%/}"
# 路径 SHA-256（- 表示不校验）
FILES=(
    "data/ip2region_v4.xdb a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8"
    "data/ip2region_v6.xdb 1f0be1ffbbc3e4eeef10f354e01355f22f57ec649a496a17fd602539f3d384c1"
    "LICENSE.md -"
)

die() { echo "✗ $*" >&2; exit 1; }
ok() {
    if [ "$2" = - ]; then [ -s "$1" ]; else [ "$(shasum -a 256 "$1" | cut -d' ' -f1)" = "$2" ]; fi
}
mkdir -p "$DEST"
for entry in "${FILES[@]}"; do
    path="${entry% *}"
    want="${entry##* }"
    name="$(basename "$path")"
    out="$DEST/$name"
    if [ -f "$out" ] && ok "$out" "$want"; then
        continue
    fi
    tmp="$(mktemp "$DEST/.${name}.XXXXXX")"
    if [ -n "${IP2REGION_SRC:-}" ]; then
        cp "$IP2REGION_SRC/$path" "$tmp" || { rm -f "$tmp"; die "本地没有 $IP2REGION_SRC/$path"; }
    else
        echo "==> 下载 ip2region $name"
        curl -fL --retry 3 --connect-timeout 15 --max-time 600 -o "$tmp" "$BASE/$path" \
            || { rm -f "$tmp"; die "下载 $BASE/$path 失败；可以设 IP2REGION_SRC 从本地拷贝，或 IP2REGION_BASE_URL 换镜像"; }
    fi
    ok "$tmp" "$want" || { rm -f "$tmp"; die "${name} 的 SHA-256 不对，没有使用"; }
    chmod 644 "$tmp"
    mv -f "$tmp" "$out"
done
chmod 644 "${DEST}"/*
echo "ip2region 库已就绪：${DEST}（提交 ${COMMIT:0:7}）"
