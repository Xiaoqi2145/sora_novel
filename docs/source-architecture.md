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

## 能力边界

不同站点不要求拥有完全相同功能。`SourceCapabilities` 显式声明搜索作者、分页、
远程书架、投票、评论与章节下载能力，UI 根据能力控制入口。

当前文库8提供远程书架、投票和评论；哔哩轻小说不提供这些账号/编辑功能。
两者都已接入章节下载。章节缓存、阅读进度、书签和全文检索继续使用
来源感知的 `(aid, cid)` 复合键，与远程仓库选择相互独立。

文库8远程书架只在六个分组全部成功时替换本地快照；任一请求、登录页或解析
失败都会保留旧表并返回失败分组。同一同步器的重叠请求串行执行，避免旧结果
覆盖新结果。

## 未完成

- 本地书架与文库8远程书架尚未拆成两个独立组件。
- 账号登录、投票和评论仍由文库8专属实现承担，尚未抽象成可选能力接口。
- 搜索 ViewModel 仍直接解析 Bili URL。
- `NovelInfo` 已要求显式来源，但其站点专属字段仍需在后续批次收敛为公共详情模型。
- 首页发现与搜索来源 UI 仍未完全由注册表驱动，URL 导入也尚未迁移到
  `SourceUrlResolver`。

2026-11-04 核对后的实施顺序、迁移规则和验收标准见
[多源架构后续重构方案](./plan/source-parity-refactor-plan.md)。
