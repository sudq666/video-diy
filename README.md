# video-diy

基于 [iDuanJu](https://github.com/my-name-is-alan/iDuanJu)（GPL-3.0）的 **Android TV 自用改版**，界面按「影视仓」风格重做：

- 黑底 + 顶部纯文字分类 tab（只显示当前选中订阅源的分类）+ 图标工具条 + 5 列竖版海报墙
- 工具条「线路」= 订阅源切换，只列出**自己已经打开**的订阅源
- 成人开关从片源页与「我的」常规列表撤掉，收进 **我的 → 开发者模式**（4 位数字密码保护，密码可修改）
- 入口保留 `LAUNCHER` + `LEANBACK_LAUNCHER` 双声明：部分电视盒子桌面只列 `LAUNCHER` 应用，删掉会让图标消失；TV 界面（`LEANBACK_LAUNCHER`）是唯一主界面

## 构建

```bash
cd android
./gradlew :app:assembleRelease -Pidj.tdlib=false
```

- JDK 17，Android SDK（compileSdk 35）
- `-Pidj.tdlib=false` 关闭 Telegram TDLib 这一可选源集
- 产物：`android/app/build/outputs/apk/release/app-release.apk`
- 需要 `STV/Resources/Plugins`（内置订阅源）与 `STV/Resources/Licenses`，仓库里已带

## 在线升级

App 内「我的 → 检查更新」读取本仓库的 GitHub Releases：

- Release tag 形如 `v1.0.40-android`，正文写更新说明
- 资产里放一个 `.apk`（当前为 `video-diy-<version>-android.apk`）
- 下载通道：自建/公共镜像前缀（「更新加速镜像」）优先，GitHub 直连兜底

发新版本的步骤：改 `android/app/build.gradle.kts` 的 `versionCode` / `versionName`，编译，建一个 tag 更高的 Release 并上传 APK。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。上游版权归 iDuanJu 作者所有。
