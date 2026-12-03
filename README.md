# 聚幕 TV

**聚幕 TV 是 MyDouyin 的非官方 Android TV 移植版。** 以 `margbug01/MyDouyin v0.2.65` 为基线，沿用上游的平台客户端和部分流媒体处理代码，将七种模式移植到电视端。Android TV 适配包括遥控器焦点、顶部导航、海报列表、本机记录，以及使用 AndroidX Media3 的应用内播放。 [MyDouyin 原项目](https://github.com/margbug01/MyDouyin) · [原版中文说明与截图](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/README.md) · [English README](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/README.en.md)

## 安装与更新

- 当前开发版为 `0.4.6-dev`，适用 Android TV 7.0（API 24）及以上。APK 包含 `armeabi-v7a`、`arm64-v8a`、`x86` 和 `x86_64` 四种架构。已在小米 MiTV-MFTR0 上覆盖安装，并在 Android 14 TV 模拟器上测试界面与播放。
- 将 `JumuTV-0.4.6-dev.apk` 传到电视安装，或通过已连接电视的 ADB 执行下方命令。安装后在电视应用列表中打开「聚幕 TV」，也可以从 Aerial TV 的应用列表打开。
- 原名称为 MyDouyin TV，安装包名仍为 `io.github.mydouyintv`。使用相同签名的 APK 覆盖安装可保留本机片源、收藏、历史和代理设置。

```powershell
adb install -r .\JumuTV-0.4.6-dev.apk
```

## 遥控器操作

| 场景 | 操作 |
| --- | --- |
| 切换平台 | 打开左上角平台下拉菜单，用上下键选中平台，按确定进入。 |
| 浏览与加载更多 | 在顶部用左右键选择栏目。进入海报列表后，支持分页的页面可以在最后一行按下加载更多。 |
| 筛选 | 红果发现页右侧切换推荐、真人剧和漫剧。人人视频可切换频道和榜单，YouTube 可切换探索主题。历史页可按平台筛选。菜单打开时定位当前选项，返回键收起菜单并回到原按钮。 |
| 播放 | 短按确定播放或暂停。左右键快退、快进，上下键切换队列中的视频或分集。长按确定或按菜单键打开收藏、点播倍速和选集等操作。 |
| 续播 | 从「历史」中打开条目。点播有可用的地址和已保存的进度时，会从断点继续。 |

### TikTok 与 YouTube 的代理

两个平台共用顶部栏的「海外代理」。混合端口直接填电视可访问的 `主机:端口`，例如 `192.168.9.10:7890`，应用会使用该端口的 HTTP 代理。也可填写完整的 `http://`、`https://`、`socks5://` 或 `socks5h://` 地址。纯 SOCKS5 端口请注明 `socks5://`。

保存后会记住上次输入。停用时改用电视当前网络，地址仍会在下次打开时回填，按「保存并启用」即可恢复。该设置用于 TikTok 和 YouTube 通过 Go 桥接发出的平台请求和经桥接转发的媒体流，其他模式使用各自的网络路径。

### 添加影视来源

进入「影视库」，用「添加链接」导入 HTTP(S) 媒体直链、M3U/M3U8 或兼容的 JSON 目录。也可以用「打开文件」选择电视上的媒体文件或列表。部分 `type 0` / `type 1` 站点支持返回 JSON 影视列表和站内搜索。影视库的影片、订阅和直播源由用户自行添加。

## 移植范围

| 模式与原版名称 | TV 版已接入 | 与桌面版的主要差距 |
| --- | --- | --- |
| 抖音 · MyDouyin | 引力场、精选、搜索、直播列表、视频详情、只读评论、点播 | 登录、关注与朋友、云端记录、互动、字幕和直播画质。历史中的临时地址过期后可能无法续播。 |
| 红果短剧 · MyHongguo | 发现、真人剧、漫剧、榜单、上新、搜索、选集和播放 | 多维分类、演员榜、追剧管理、剧评与弹幕。 |
| TikTok · MyTikTok | 推荐、搜索、直播列表、海外代理和取流 | 登录、关注、创作者主页、字幕翻译和互动。模拟器曾遇到平台验证，真实节点下的起播待复测。 |
| 哔哩哔哩 · MyBili | 推荐、热门、排行榜、番剧索引、直播列表、BV 号、选集、只读评论、访客播放、扫码登录入口 | 扫码完成和云端同步待验收。番剧与直播、画质档、弹幕和互动仍有缺口。 |
| YouTube · MyYouTube | 首页、探索、直播列表、搜索、设备授权、账号栏目入口、海外代理 | 曾复现 SABR 起播 HTTP 403。授权后同步、部分列表分页、字幕与互动仍待完成或验收。 |
| 人人视频 · MyRenren | 首页、频道、榜单、搜索、海报、选集和播放 | 多维分类、登录、云端历史收藏、清晰度档位、预告片与弹幕。 |
| 影视库 · MyTV | 媒体直链、M3U/HLS、部分 JSON 站点、本地文件、收藏和历史 | 完整 TVBox 生态、T4/Type 3、OpenList/WebDAV、跨源搜索、字幕和投屏。 |

桌面版的功能明细、安装方法和性能数据见上游文档。 [七模式完整说明](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/README.md) · [桌面版更新日志](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/CHANGELOG.md) · [桌面版性能记录](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/PERFORMANCE.md)

## 源码、协议与构建

- `backend/internal/` 收录上游的 `bili`、`dy`、`hg`、`media`、`netproxy`、`rr`、`sign`、`tiktok` 和 `yt`。电视端适配包括 YouTube 常规音视频合一流的解析，以及桥接所需的编解码能力与代理探测适配。基线为 `v0.2.65`，提交 `00826269dc9a0f919cdc2fad67a5e70fdea1fb8f`。 [上游源码](https://github.com/margbug01/MyDouyin/tree/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f)
- `backend/cmd/tvbridge/` 是 TV 移植的 Go 桥接入口。Android 端通过进程标准输入输出交换 JSON，部分流由 `127.0.0.1` 上的 HTTP 服务交给播放器。`app/` 包含 Android TV 界面、遥控器交互、片源导入和播放器集成。
- 播放端集成 AndroidX Media3，使用 HTTP(S) 媒体直链、HLS 或 DASH。Android TV 的实际解码能力取决于设备及其固件。

Windows 构建使用 JDK 17、Android SDK 36、Build Tools 35.0.0、Gradle 8.14.3、Go 1.27.3 和 Android NDK r28c。脚本默认使用 `D:\Dev\Env` 中的工具，可通过 `-DevRoot` 指定其他目录。在项目根目录运行下方命令，脚本会编译四种架构的桥接程序，执行 Go 和 Android 单元测试及 Android Lint。构建结果位于 `app/build/outputs/apk/debug/app-debug.apk`。

```powershell
& .\tools\build-android.ps1
```

## 原项目与致谢

- 感谢 **margbug01** 和 MyDouyin 的贡献者。聚幕 TV 在其桌面版的平台访问、媒体处理和七模式设计基础上做 Android TV 移植。 [MyDouyin](https://github.com/margbug01/MyDouyin) · [移植基线 v0.2.65](https://github.com/margbug01/MyDouyin/releases/tag/v0.2.65)
- 红果客户端沿用原项目对 **openhongguo** 的集成和对应分支，保留上游对修复贡献者的致谢。抖音客户端也保留 MyDouyin 源码中注明的签名实现出处。 [beilunyang/openhongguo](https://github.com/beilunyang/openhongguo) · [J3n5en/openhongguo](https://github.com/J3n5en/openhongguo) · [margbug01/openhongguo 版本](https://github.com/margbug01/openhongguo/tree/cb2a78aaa519) · [Evil0ctal/Douyin_TikTok_Download_API](https://github.com/Evil0ctal/Douyin_TikTok_Download_API)
- **原版桌面项目致谢**。MyGo 用于桌面 UI 和系统播放器，purego 用于调用原生库，h265 用于桌面端 HEVC/HEIC。FongMi/TV 和 alist-tvbox 是原版 MyTV 的兼容参照，xiugou-tv 是原版可选安卓源引擎的上游，采用 GPL-3.0。 [MyGo](https://github.com/egoist/mygo) · [purego](https://github.com/ebitengine/purego) · [h265](https://github.com/gen2brain/h265) · [FongMi/TV](https://github.com/FongMi/TV) · [alist-tvbox](https://github.com/power721/alist-tvbox) · [xiugou-tv](https://github.com/qfw66/xiugou-tv) · [原版友链 LINUX DO](https://linux.do)
- **Android TV 移植使用的库**。AndroidX Media3 提供播放，ZXing 生成授权二维码。Go 和 Android 运行时依赖及各自许可证见第三方许可清单。 [Media3](https://github.com/androidx/media) · [ZXing](https://github.com/zxing/zxing) · [第三方许可清单](app/src/main/assets/licenses/THIRD_PARTY_NOTICES.md)

## 开源许可与使用说明

本移植版按 **Apache License 2.0** 分发，MyDouyin 的 `Copyright 2026 margbug01` 已保留。第三方组件适用其各自的许可证。再分发时应保留相应许可与归属声明，并按 Apache 2.0 标明对上游文件的修改。源码附有协议全文，按本仓库构建的 APK 会将许可与声明打包到 `assets/licenses/`。 [Apache 2.0 全文](LICENSE) · [TV 移植归属声明](app/src/main/assets/licenses/NOTICE) · [MyDouyin 原始许可证](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/LICENSE)

应用会连接所选视频平台或用户填写的站点读取内容。片源、跨平台历史、收藏、播放进度、代理设置和已支持的登录会话存放在电视的应用数据中。各平台名称用于标识来源，聚幕 TV 与各视频平台无官方关联。请遵守对应平台的服务条款，并确认有权访问和使用自行添加的片源。
