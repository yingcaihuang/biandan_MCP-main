#!/usr/bin/env bash
# usage: screenshot.sh <out.png>
set -euo pipefail
source "$(dirname "$0")/env.sh"
mkdir -p "$(dirname "$1")"
adb exec-out screencap -p > "$1"
