#!/usr/bin/env bash
# 把上游 iDuanJu 最新源码铺到仓库，保留我们自己的文件。
# 只同步 android/ shared/ STV/ 三个保留模块；上游其余 iOS/桌面/小说模块不回流。
# 环境变量：UP_COMMIT
set -euo pipefail

UP_COMMIT="${UP_COMMIT:?缺少 UP_COMMIT}"
UP_REPO="my-name-is-alan/iDuanJu"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
conflicts="$tmp/conflicts.txt"
: > "$conflicts"

hdr=(-H 'User-Agent: video-diy-sync')
if [ -n "${GH_TOKEN:-}" ] && [ "${GH_TOKEN:-none}" != "none" ]; then
  hdr+=(-H "Authorization: Bearer $GH_TOKEN")
fi
curl -fsSL "${hdr[@]}" "https://api.github.com/repos/$UP_REPO/zipball/$UP_COMMIT" -o "$tmp/up.zip"
mkdir -p "$tmp/up"
unzip -qo "$tmp/up.zip" -d "$tmp/up"
src=$(find "$tmp/up" -mindepth 1 -maxdepth 1 -type d | head -1)

# 自有文件冲突提示：上游也改了同路径的，记录下来供人工复核（不覆盖我们版本）。
while IFS= read -r p || [ -n "$p" ]; do
  p="${p%$'\r'}"
  [ -z "$p" ] && continue
  case "$p" in \#*) continue ;; esac
  if [ -e "$p" ] && [ -e "$src/$p" ] && ! diff -rq "$src/$p" "$p" >/dev/null 2>&1; then
    echo "- \`$p\`：上游也改了这个文件，已保留我们的版本，需人工看要不要吸收上游改动。" >> "$conflicts"
  fi
done < scripts/own-video-diy.txt

# 本地优先：已存在文件一律保留我们版本，上游只并入本地没有的新文件；不 --delete、不覆盖改造版。
for mod in android shared STV; do
  rsync -a --ignore-existing --exclude '.git/' "$src/$mod/" "$mod/"
done

echo "同步完成：iDuanJu ${UP_COMMIT:0:7}"
if [ -s "$conflicts" ]; then
  echo "以下文件与上游同名但保留我们的版本："
  cat "$conflicts"
  {
    echo "### 上游同步提示"
    cat "$conflicts"
  } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
fi
