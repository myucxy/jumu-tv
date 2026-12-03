# 第三方项目与许可证

本清单记录聚幕 TV `0.4.6-dev` 的移植来源和运行时组件。Apache 2.0 全文见同目录的 [LICENSE](LICENSE)。各组件的版权和额外条款以随附许可文件和上游声明为准。

| 组件 | 版本及用途 | 许可证与来源 |
| --- | --- | --- |
| MyDouyin | `v0.2.65`，沿用的平台客户端和部分流媒体处理代码 | Apache-2.0 · [归属声明](NOTICE) · [上游源码](https://github.com/margbug01/MyDouyin/tree/00826269dc9a0f919cdc2fad67a5e70fdea1fb8f) |
| openhongguo | 红果 Go SDK，`go.mod` 使用 `margbug01/openhongguo` 的 `cb2a78aaa519` 分支提交。上游 MyDouyin 的部分红果签名代码也来自该提交。 | Apache-2.0 · [随附许可证](openhongguo-LICENSE.txt) · [原 SDK](https://github.com/beilunyang/openhongguo) · [分支提交](https://github.com/margbug01/openhongguo/tree/cb2a78aaa519) |
| Douyin_TikTok_Download_API | MyDouyin 的 `internal/sign/abogus.go` 注明其中实现移植自该项目的 Python 代码 | Apache-2.0 · [随附许可证](Douyin_TikTok_Download_API-LICENSE.txt) · [上游项目](https://github.com/Evil0ctal/Douyin_TikTok_Download_API) |
| Brotli | `v1.3.0`，Go Brotli 库 | MIT · [随附许可证](brotli-LICENSE.txt) · [上游项目](https://github.com/andybalholm/brotli) |
| Coder WebSocket | `v1.8.15`，Go WebSocket 库 | ISC · [随附许可证](websocket-LICENSE.txt) · [上游项目](https://github.com/coder/websocket) |
| Go 工具链与运行时 | `1.27.3`，随桥接程序编译的 Go 运行时、标准库及其内置的 `x/crypto`、`x/net` 和 `x/text` 代码 | BSD-3-Clause · [随附许可证](go-LICENSE.txt) · [专利授权](go-PATENTS.txt) · [上游项目](https://go.dev/) |
| golang.org/x/net | `v0.59.0`，网络与代理支持 | BSD-3-Clause · [随附许可证](x-net-LICENSE.txt) · [专利授权](x-net-PATENTS.txt) · [上游项目](https://golang.org/x/net) |
| golang.org/x/text | `v0.42.0`，Go 间接依赖 | BSD-3-Clause · [随附许可证](x-text-LICENSE.txt) · [专利授权](x-text-PATENTS.txt) · [上游项目](https://golang.org/x/text) |
| AndroidX Media3 与 AndroidX 支持库 | Media3 `1.8.1`，含 ExoPlayer、HLS、DASH 和底层组件。其余 AndroidX 组件的实际版本可在 `debugRuntimeClasspath` 中查询。 | Apache-2.0 · [协议全文](LICENSE) · [Media3 源码](https://github.com/androidx/media/tree/1.8.1) · [AndroidX 源码](https://github.com/androidx/androidx) |
| ZXing Core | `3.5.3`，二维码编码 | Apache-2.0 · [随附许可证](ZXing-LICENSE.txt) · [上游声明](ZXing-NOTICE.txt) · [上游源码](https://github.com/zxing/zxing/tree/zxing-3.5.3) |
| Guava 与 failureaccess | `33.3.1-android` 和 `1.0.2`，Media3 运行时依赖 | Apache-2.0 · [协议全文](LICENSE) · [Guava 源码](https://github.com/google/guava/tree/v33.3.1) |
| Kotlin 标准库和 JetBrains Annotations | Kotlin `1.8.0` 与 Annotations `13.0`，AndroidX 传递依赖。Kotlin 由 JetBrains s.r.o. 及各贡献者维护。 | Apache-2.0 · [协议全文](LICENSE) · [Kotlin 源码](https://github.com/JetBrains/kotlin/tree/v1.8.0) · [JetBrains Annotations](https://github.com/JetBrains/java-annotations) |

## 构建和测试

JUnit `4.13.2` 用于 Android 单元测试，适用 EPL-1.0。原桌面项目工具与可选引擎的出处见仓库 README 的「原项目与致谢」。 [JUnit 4](https://github.com/junit-team/junit4/tree/r4.13.2)
