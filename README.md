<div align="center">

  <img src="./README/logo.png" alt="Hikari Novel" height="200">

  # Hikari Novel

  <div>
    <img alt="Last commit" src="https://img.shields.io/github/last-commit/Xiaoqi2145/wenku8reader?style=for-the-badge&color=%23478da7">
    <img alt="License" src="https://img.shields.io/badge/License-MIT-Green?style=for-the-badge&color=rgb(164%2C25%2C49)">
  </div>

  <p>轻小说文库第三方 Android 客户端，Material 3 风格，聚焦阅读、缓存与离线导出</p>

</div>

> [!IMPORTANT]
> 本项目与轻小说文库官方无关，内容与封面版权归原作者及站点所有。客户端仅提供访问、阅读和导出工具，不存储或分发作品内容。

## 当前状态

这是一个仍在维护中的 Android 客户端。当前重点不是扩展功能数量，而是把已有阅读链路做稳、把站点适配跟上，并补齐可以复现的验证。

- 支持 Android 7.0 及以上（API 24+），当前版本 `3.9.11`（`versionCode 261014`）。
- 同时支持轻小说文库与哔哩轻小说两个内容源。
- 阅读器覆盖横向翻页与竖向滚动，包含目录跳转、书签、搜索、字号与行距调整、明暗主题。
- 支持章节缓存、下载与 EPUB 3 导出，图片资源会随导出内容一并处理。
- 登录、书架、详情与阅读主流程已按当前站点行为适配；站点策略变化仍可能导致临时不可用。

> [!NOTE]
> 目前主要按手机布局验证，平板适配尚未完成。`targetSdk` 仍为 34，升级前需要重新验证 edge-to-edge 与阅读器布局。

## 阅读与数据

阅读核心已从单个仓库逐步拆分为可测试的领域组件：

- `ReaderSessionCoordinator` 统一横向与竖向阅读的章节导航、加载代次、预取和进度保存。
- `ChapterCache`、`ChapterLoader`、`ReaderProgressStore`、`ChapterPrefetcher` 分别负责缓存、加载、进度与预取。
- `ReaderAnchor` 是阅读进度主模型，记录章节、段落与字符偏移；旧横向/竖向历史表按需惰性迁移。
- 章节缓存与进度使用 `(aid, cid)` 区分不同内容源，避免同章节号串读或覆盖。
- 竖向阅读在排版变化、旋转或进程重建后按字符锚点近似恢复；横向阅读保留页码百分比兼容。

源码层面的阶段一至阶段六已经落地，阶段七的设备与性能验证仍未完成。实现边界见
[阅读核心重构计划](./docs/plan/reader-core-refactor-plan.md)、
[阶段六迁移契约](./docs/reader-data-migration-phase6.md) 与
[当前问题清单](./docs/reader-issues.md)。

## 站点适配

上游停更后，站点边缘策略变化曾导致登录、详情页与书架失效。本仓库对这些请求特征做了针对性适配，并以真实站点响应验证。

### 轻小说文库

| 规则 | 当前处理 |
| --- | --- |
| 请求身份 | 使用站点放行的官方 App 请求特征 |
| 压缩协商 | 对 Web 节点用 `br, gzip` 避开单独 `gzip` 质询，显式解码 gzip，并在挑战或 Brotli 响应时回退 `identity` |
| 查询串 | 对 `charset` 参数做大小写敏感规避，服务端仍按原编码返回 |
| 阅读页 Referer | 为 `reader.php` 补同站根 `Referer` |
| 质询与等待 | 识别 Cloudflare 质询响应并用放行头/备用节点重试，同时统一超时边界 |

对应实现集中在
[`Wenku8Headers`](./app/src/main/java/com/cyh128/hikari_novel/data/source/remote/Wenku8Headers.kt)、
[`Wenku8WebUrls`](./app/src/main/java/com/cyh128/hikari_novel/data/source/remote/Wenku8WebUrls.kt)
与 `HikariApp.Wenku8WebHeadersInterceptor`。

### 哔哩轻小说

搜索不是普通表单请求，而是三段守卫流程：

1. 请求 `search_guard=css`，取得 `jieqiSearchCss`。
2. 请求 `search_guard=js`，从脚本取得 `jieqiSearchJs`。
3. 请求 `search_guard=redeem`，取得一次性 `jieqiSearchTicket`。
4. 提交 `searchkey` 时必须携带 ticket；成功后站点返回 `302` 到小说详情页。

客户端会复用可重放的 CSS/JS 守卫 Cookie，ticket 只用于当次 POST，不持久化。整个搜索流程共享统一截止时间，避免“守卫等待 + 重试等待”串行叠加。详情、目录和章节请求使用同站 `Referer`，遇到限流会按 `Retry-After` 或短退避重试。

相关实现见
[`Network.kt`](./app/src/main/java/com/cyh128/hikari_novel/data/source/remote/Network.kt)、
[`BiliNovelRepository.kt`](./app/src/main/java/com/cyh128/hikari_novel/data/repository/BiliNovelRepository.kt)
与 [`BiliNovelParser.kt`](./app/src/main/java/com/cyh128/hikari_novel/data/source/remote/BiliNovelParser.kt)。

## 构建与验证

在可访问 Google Maven、Maven Central 与 JitPack 的环境中执行：

```powershell
.\gradlew.bat :app:testDebugUnitTest --no-daemon
.\gradlew.bat :app:assembleDebug --no-daemon
```

需要设备或模拟器时：

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest --no-daemon
```

当前已在本机验证：

- `testDebugUnitTest`：236 个用例通过，覆盖阅读领域、解析器、数据库迁移辅助逻辑与哔哩轻小说搜索流程。
- `assembleDebug`：通过，可产出按 ABI 拆分的调试 APK 与 universal APK。
- 哔哩轻小说搜索：本机模拟守卫流程通过；真实站点手工重放返回 `302 /novel/2044.html`。

尚未完成：

- 阶段七的真机、Room migration、旋转/重建、长章节性能与内存回归。
- 完整 `connectedDebugAndroidTest`。当前工作环境没有连接 Android 设备。
- 正式 release 与 tag 发布。仓库目前仍处于源码维护阶段。

阶段七的检查矩阵见 [阅读器灰度验证与性能清单](./docs/reader-validation-phase7.md)。

## 已知限制

以下问题已确认存在，尚未在本轮改动中处理：

| 类别 | 限制 |
| --- | --- |
| 安全 | 客户端仍全局关闭 TLS 主机名校验，登录凭据存在中间人风险 |
| 安全 | 签名文件与弱密码仍随仓库保存，debug/release 共用签名配置 |
| 网络 | Manifest 仍允许明文流量，部分旧接口使用 HTTP |
| 发布 | `targetSdk = 34`，低于当前 Google Play 要求 |
| 稳定性 | 下载编排仍在 `ReaderRepository` 门面中，暂停、删除与图片清理的竞态仍待收敛 |

站点策略和第三方接口都可能随时变化，本项目不承诺任何时段内的持续可用性。使用前请自行确认内容来源与所在地法律法规。

## 软件截图

**浅色模式**

<div align="center">
  <img src="./README/1d.jpg" width="30%" alt="浅色模式截图 1">
  <img src="./README/2d.jpg" width="30%" alt="浅色模式截图 2">
  <img src="./README/3d.jpg" width="30%" alt="浅色模式截图 3">
</div>

**深色模式**

<div align="center">
  <img src="./README/1n.jpg" width="30%" alt="深色模式截图 1">
  <img src="./README/2n.jpg" width="30%" alt="深色模式截图 2">
  <img src="./README/3n.jpg" width="30%" alt="深色模式截图 3">
</div>

## 来源与致谢

本仓库源自 [15dd/wenku8reader](https://github.com/15dd/wenku8reader)，原项目已归档。感谢原作者及所有贡献者完成的基础工作；当前仓库在其基础上继续维护。

也感谢 [light-novel-library_Wenku8_Android](https://github.com/MewX/light-novel-library_Wenku8_Android) 提供的数据来源参考。
