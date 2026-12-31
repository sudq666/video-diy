#!/usr/bin/env bash
# 出包：递增版本号 → 解码签名 → release 编译 → 发 GitHub Release → 回写 state。
# 环境变量：UP_COMMIT
set -euo pipefail
cd "$GITHUB_WORKSPACE"

# ---------- 1. 版本号 ----------
python3 - <<'PY'
import json, re, os
s = json.load(open('scripts/state.json'))
vc = int(s['versionCode']) + 1
cur = s['versionName']
m = re.match(r'^(\d+)\.(\d+)\.(\d+)(.*)$', cur)
vname = f"{m.group(1)}.{m.group(2)}.{int(m.group(3))+1}{m.group(4)}"
tag = f"v{vname}"
asset = f"video-diy-{vname}.apk"
open(os.path.join(os.environ['RUNNER_TEMP'], 'ver.env'), 'w').write(
    f"VC={vc}\nVNAME={vname}\nTAG={tag}\nASSET={asset}\n")
PY
# shellcheck disable=SC1090
source "$RUNNER_TEMP/ver.env"
echo "本次版本：$VC / $VNAME（$TAG）"

# ---------- 2. 签名 ----------
# 公开仓不入库签名材料：CI 走 GitHub Secrets（VIDEODIY_KEYSTORE_*）；本地手动出包兜底 signing/ 文件。
ks="$RUNNER_TEMP/video-diy-merge.keystore"
if [ -n "${VIDEODIY_KEYSTORE_B64:-}" ]; then
  base64 -d <<<"$VIDEODIY_KEYSTORE_B64" > "$ks"
  export ANDROID_KEYSTORE_PATH="$ks"
  export ANDROID_KEYSTORE_PASSWORD="${VIDEODIY_KEYSTORE_PASSWORD:?缺 VIDEODIY_KEYSTORE_PASSWORD secret}"
  export ANDROID_KEY_ALIAS="${VIDEODIY_KEY_ALIAS:?缺 VIDEODIY_KEY_ALIAS secret}"
else
  base64 -d signing/keystore.b64 > "$ks"
  sign=$(python3 -c "import json;print(json.dumps(json.load(open('signing/signing.json'))))")
  export ANDROID_KEYSTORE_PATH="$ks"
  export ANDROID_KEYSTORE_PASSWORD=$(python3 -c "import json,sys;print(json.loads(sys.argv[1])['storePassword'])" "$sign")
  export ANDROID_KEY_ALIAS=$(python3 -c "import json,sys;print(json.loads(sys.argv[1])['keyAlias'])" "$sign")
fi

# ---------- 3. 编译 release ----------
(
  cd android
  chmod +x gradlew
  VIDEODIY_VERSION_CODE="$VC" VIDEODIY_VERSION_NAME="$VNAME" \
    ./gradlew :app:assembleRelease --console=plain
)
apk="android/app/build/outputs/apk/release/app-release.apk"
[ -f "$apk" ] || { echo "没有找到 release 产物"; exit 1; }

# 兜底回写默认版本号，保证本地再编一致（失败不阻断发版）
sed -i "s/?: 142/?: $VC/" android/app/build.gradle.kts || true
sed -i "s/System.getenv(\"VIDEODIY_VERSION_NAME\") ?: \"[^\"]*\"/System.getenv(\"VIDEODIY_VERSION_NAME\") ?: \"$VNAME\"/" android/app/build.gradle.kts || true

# ---------- 4. 校验包名与版本 ----------
aapt2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
badging=$("$aapt2" dump badging "$apk" 2>/dev/null | head -1 || true)
echo "包信息：$badging"
case "$badging" in
  *"package: name='app.iduanju'"*) ;;
  *) echo "包名校验未通过：$badging"; exit 1 ;;
esac

# ---------- 5. 发布 ----------
sha=$(sha256sum "$apk" | cut -d' ' -f1)
size=$(stat -c%s "$apk")
out="$ASSET"
cp "$apk" "$out"

cat > "$RUNNER_TEMP/notes.md" <<NOTES
自动跟随上游：iDuanJu ${UP_COMMIT:0:7}

- 在线更新镜像优先（gh-proxy.com）→ ghfast.top → api.github.com 直连兜底
- 本包签名与红果/果幕合并密钥一致

versionCode=$VC
versionName=$VNAME
minSdk=21
size=$size
sha256=$sha
NOTES

for attempt in 1 2 3; do
  if gh release create "$TAG" "$out" \
      --title "$VNAME" \
      --notes-file "$RUNNER_TEMP/notes.md"; then
    break
  fi
  if [ "$attempt" -lt 3 ]; then
    echo "发版第 $attempt 次返回错误，10 秒后重试..."
    sleep 10
  else
    echo "发版三次均失败"
    exit 1
  fi
done

# ---------- 6. 回写状态 ----------
python3 - "$VC" "$VNAME" "$TAG" "$ASSET" "$size" "$sha" <<'PY'
import json, sys
vc, vname, tag, asset, size, sha = sys.argv[1:7]
size = int(size)
p = 'scripts/state.json'
s = json.load(open(p))
s['versionCode'] = int(vc)
s['versionName'] = vname
s['tag'] = tag
s['asset'] = asset
s['size'] = size
s['sha256'] = sha
json.dump(s, open(p, 'w'), ensure_ascii=False, indent=2)
open(p, 'a').write("\n")
PY

# ---------- 7. 精准提交 ----------
git config user.name "upstream-bot"
git config user.email "upstream-bot@users.noreply.github.com"
# 只回写版本台账与默认版本号；出包 APK、现场并入的上游杂物不提交进 main
git add scripts/state.json android/app/build.gradle.kts
git commit -m "chore: 跟随上游出 $VNAME（$TAG）" || echo "没有需要提交的改动"
git push
