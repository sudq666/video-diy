#!/usr/bin/env bash
# 查询上游 iDuanJu main 最新提交，和 scripts/state.json 里记录的已同步版本比对。
set -euo pipefail

api() {
  local hdr=(-H 'User-Agent: video-diy-sync')
  if [ -n "${GH_TOKEN:-}" ] && [ "${GH_TOKEN:-none}" != "none" ]; then
    hdr+=(-H "Authorization: Bearer $GH_TOKEN")
  fi
  curl -fsSL "${hdr[@]}" "$1"
}

UP_REPO="my-name-is-alan/iDuanJu"
up=$(api "https://api.github.com/repos/$UP_REPO/commits?per_page=1" |
  python3 -c 'import sys,json;print(json.load(sys.stdin)[0]["sha"])')

old=$(python3 -c "import json;print(json.load(open('scripts/state.json'))['upstream_commit'])")

changed=false
[ "$up" != "$old" ] && changed=true

echo "上游 iDuanJu=${up:0:7}（已同步 ${old:0:7}）"
echo "上游是否有更新：$changed"

{
  echo "upstream=$up"
  echo "changed=$changed"
} >> "${GITHUB_OUTPUT:-/dev/stdout}"
