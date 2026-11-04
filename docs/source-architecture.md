# 内容源架构

当前共享内容链路以 `NovelProvider` 为统一入口，不再由阅读器、详情页或导出器
直接选择具体站点仓库。

## 结构

```text
UI / ReaderRepository / EpubExporter
              |
       NovelProviderRegistry
              |
       +------+------+
       |             |
 Wenku8Provider  BiliNovelProvider
       |             |
 Wenku8Repository BiliNovelRepository
```

`NovelProvider` 统一负责搜索、详情、目录、章节正文、图片下载和来源页地址。
`BookKey(source, remoteId)` 是新的显式书籍标识；历史裸数字 ID 仍解析为文库8，
`bili:` 前缀解析为哔哩轻小说。空 ID、重复前缀和未知前缀会被拒绝，
`NovelCover` 与 `Novel` 直接持有 `BookKey`，旧 `aid` 属性仅作为存储键派生值。

可选能力通过 `ProviderFeatures` 发布。`SourceAccount`、`RemoteBookshelfProvider`、
`VotingProvider` 和 `CommentsProvider` 是具名接口；能力布尔值由同一注册结果中的
对象存在性派生，不另维护一份声明。

账号操作携带 `(source, accountId, generation)` 上下文。登录、退出或切换会话会
递增代次，旧请求在提交前校验失败，不能写入新账号视图。

来源显示名与排序由 `SourceCatalog` 从注册表生成；URL 导入通过可选的
`SourceUrlResolver` 返回 `BookKey`。搜索结果统一为 `SearchPage(items, nextPage)`，
请求捕获 `(source, keyword, field, generation)`，迟到响应被丢弃，失败不跳页。

`DiscoveryProvider` 是首页发现入口的可选能力。当前推荐、分类、排行和完结由
文库8适配器提供；没有该能力的来源仍可使用搜索与本地收藏。

## 能力边界

不同站点不要求拥有完全相同功能。`SourceCapabilities` 显式声明搜索作者、分页、
远程书架、投票、评论与章节下载能力，UI 根据能力控制入口。

当前文库8提供远程书架、投票和评论；哔哩轻小说不提供这些账号/编辑功能。
两者都已接入章节下载。章节缓存、阅读进度、书签和全文检索继续使用
来源感知的 `(aid, cid)` 复合键，与远程仓库选择相互独立。

provider 边界把失败归一化为 `SourceException`，区分不支持、未登录、拒绝访问、
限流、超时、未找到、解析失败和网络失败。原始 cause、HTTP 状态与
`retryAfterMillis` 保留在异常中；协程取消直接传播。

文库8远程书架只在六个分组全部成功时替换本地快照；任一请求、登录页或解析
失败都会保留旧表并返回失败分组。同一同步器的重叠请求串行执行，避免旧结果
覆盖新结果。

书架数据库升级到 v2。`local_library` 按 `bookStorageId` 保存来源无关收藏；
`remote_bookshelf_entries` 按 `(source, accountId, remoteEntryId)` 保存已确认账号
的远程快照。旧 `bookshelf` 表保留为兼容和待确认快照，v1→v2 会把旧书复制到
本地收藏并标记 `legacyRemoteSnapshot`。

详情页主按钮只操作本地收藏，不要求登录；远程收藏、退出登录和远程同步都不
删除本地收藏。远程快照事务按账号范围替换，账号代次变化后旧响应不能提交。

详情模型通过 `BookDetails` 暴露公共字段，趋势、热度和动画状态进入可选的
`BookExtraMetadata`；缺失值与明确否定分开表达，不再把空值显示成虚构结论。

## 未完成

- `NovelInfo` 旧字段仍在迁移期保留，后续批次应让所有调用方改用 `BookDetails`。
- 首页发现仍固定显示当前支持发现的来源入口，来源切换后的发现视图尚未产品化。
- 书架 v1→v2 迁移已有模拟器测试；真实站点账号切换和跨设备同步仍需人工冒烟。

2026-11-04 核对后的实施顺序、迁移规则和验收标准见
[多源架构后续重构方案](./plan/source-parity-refactor-plan.md)。
