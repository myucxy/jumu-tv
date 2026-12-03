# 聚幕 TV

**聚幕 TV 是 MyDouyin 的非官方 Android TV 移植版。** 在电视上用遥控器浏览抖音、红果短剧、TikTok、哔哩哔哩、YouTube 和人人视频，也可以在影视库添加自己的片源。应用支持本机收藏、跨平台观看历史和断点续播。

## 界面截图

| 哔哩哔哩首页 | 平台切换 |
| --- | --- |
| ![哔哩哔哩首页的顶部导航与视频封面](docs/screenshots/bilibili-home.png) | ![打开左上角菜单切换平台](docs/screenshots/platform-menu.png) |
| **红果短剧类型筛选** | **人人视频首页** |
| ![在红果短剧发现页右侧切换短剧类型](docs/screenshots/hongguo-filter.png) | ![人人视频首页的频道入口与影视海报](docs/screenshots/renren-home.png) |

## 安装与更新

支持 **Android TV 7.0（API 24）及以上**。从 Releases 下载 `JumuTV-v版本号.apk`，传到电视安装，或在电脑已通过 ADB 连接电视后执行以下命令。把示例文件名替换为实际的 APK 文件名。 [GitHub Releases](https://github.com/myucxy/jumu-tv/releases)

```powershell
adb install -r .\JumuTV-v0.4.7.apk
```

安装后，在电视的应用列表中打开「聚幕 TV」。使用相同签名的 APK 覆盖安装，可保留片源、收藏、历史和代理设置。

### 应用内更新

打开左上角的下拉菜单，选择「检查更新」。发现 GitHub Releases 上有新版时，选择「下载安装」。APK 校验通过后，按电视系统提示授权并确认安装。早期手动安装的开发版使用调试签名，第一次更换为 GitHub 正式版需要卸载旧版，卸载会清除旧版的本机数据。

## 使用说明

| 操作 | 遥控器用法 |
| --- | --- |
| 切换平台 | 打开左上角的下拉菜单，用上下键选择平台，按确定进入。 |
| 浏览与筛选 | 左右键选择顶部栏目。红果短剧、人人视频和 YouTube 的相关页面可用右侧菜单切换类型、频道、榜单或主题。 |
| 加载更多 | 在支持续载的列表中，移到最后一排再按下键。 |
| 播放 | 短按确定播放或暂停。左右键快退、快进，上下键切换视频或分集。长按确定或按菜单键打开收藏、倍速和选集等选项。 |
| 历史与续播 | 打开顶部「历史」，可按平台筛选记录并从已保存的进度继续观看。 |

### TikTok 和 YouTube 代理

进入任一平台，打开顶部「海外代理」。混合代理端口直接填电视可访问的 `主机:端口`，例如 `192.168.9.10:7890`。也支持 `http://`、`https://`、`socks5://` 和 `socks5h://`。纯 SOCKS5 端口请加 `socks5://`。

两个平台共用这项设置。停用后会保留上次输入的地址，再次打开时按「保存并启用」即可恢复。

### 添加影视来源

进入「影视库」→「添加链接」，可导入 HTTP(S) 媒体直链、M3U/M3U8 或兼容的 JSON 目录。通过「打开文件」可选择本地媒体或列表。影视库的影片、订阅和直播源由使用者自行添加。

## 原项目与致谢

感谢 **margbug01** 和 MyDouyin 的贡献者。聚幕 TV 基于 **MyDouyin `v0.2.65`**（提交 `00826269dc9a0f919cdc2fad67a5e70fdea1fb8f`）。桌面版的七种模式、界面截图和使用说明见原版文档。 [MyDouyin 原项目](https://github.com/margbug01/MyDouyin) · [v0.2.65 发布页](https://github.com/margbug01/MyDouyin/releases/tag/v0.2.65) · [上游源码](https://github.com/margbug01/MyDouyin/tree/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f) · [原版中文说明](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/README.md) · [English README](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/README.en.md) · [原版更新日志](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/CHANGELOG.md) · [原版性能记录](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/PERFORMANCE.md)

### MyDouyin 原版致谢

- **MyGo** 为桌面版提供 Go 跨平台原生界面、系统原生视频播放和签名增量更新。 [egoist/mygo](https://github.com/egoist/mygo)
- **openhongguo** 为红果短剧模式提供 Go SDK。感谢 J3n5en 的上游修复和 margbug01 维护的分支。 [beilunyang/openhongguo](https://github.com/beilunyang/openhongguo) · [J3n5en/openhongguo](https://github.com/J3n5en/openhongguo) · [margbug01/openhongguo](https://github.com/margbug01/openhongguo/tree/cb2a78aaa519)
- **purego** 让 Go 程序可以直接调用系统原生动态库。 [ebitengine/purego](https://github.com/ebitengine/purego)
- **h265** 提供纯 Go 的 HEVC / HEIC 解码，供桌面版显示红果短剧封面。 [gen2brain/h265](https://github.com/gen2brain/h265)
- **FongMi/TV** 是原版 MyTV 订阅解密和 T4 接口的兼容参照。 [FongMi/TV](https://github.com/FongMi/TV)
- **alist-tvbox** 将网盘和插件源统一为 T4 接口，供原版 MyTV 对接阿里、夸克和 115 网盘。 [power721/alist-tvbox](https://github.com/power721/alist-tvbox)
- **xiugou-tv** 是原版 MyTV 可选安卓源引擎的上游，采用 GPL-3.0，用于运行 `type 3` 站点。 [qfw66/xiugou-tv](https://github.com/qfw66/xiugou-tv)
- **LINUX DO** 是 MyDouyin 原版列出的社区友链。 [LINUX DO](https://linux.do)

### 源码引用与 TV 版依赖

- MyDouyin 源码注明，抖音签名代码沿用来自 **Douyin_TikTok_Download_API** 的实现。 [Evil0ctal/Douyin_TikTok_Download_API](https://github.com/Evil0ctal/Douyin_TikTok_Download_API)
- TV 版使用 **AndroidX Media3** 播放媒体，使用 **ZXing** 生成授权二维码。 [AndroidX Media3](https://github.com/androidx/media) · [ZXing](https://github.com/zxing/zxing)

## 开源许可

聚幕 TV 采用 **Apache License 2.0**，保留上游版权声明 `Copyright 2026 margbug01`。第三方组件适用各自的许可证。 [许可证全文](LICENSE) · [MyDouyin 原始许可证](https://github.com/margbug01/MyDouyin/blob/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f/LICENSE) · [NOTICE](app/src/main/assets/licenses/NOTICE) · [第三方许可](app/src/main/assets/licenses/THIRD_PARTY_NOTICES.md)

## 使用声明

本项目仅供技术研究与学习交流，请勿用于任何非法用途。聚幕 TV 与各视频平台无官方关联。使用时请遵守适用法律法规和相应平台的服务条款，仅访问有权使用的内容和片源。
