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
`bili:` 前缀解析为哔哩轻小说。

## 能力边界

不同站点不要求拥有完全相同功能。`SourceCapabilities` 显式声明搜索作者、分页、
远程书架、投票、评论与章节下载能力，UI 根据能力控制入口。

当前文库8提供远程书架、投票和评论；哔哩轻小说不提供这些账号/编辑功能。
两者都已接入章节下载。章节缓存、阅读进度、书签和全文检索继续使用
来源感知的 `(aid, cid)` 复合键，与远程仓库选择相互独立。

## 未完成

- 本地书架与文库8远程书架尚未拆成两个独立组件。
- 账号登录、投票和评论仍由文库8专属实现承担，尚未抽象成可选能力接口。
- `SearchSource` 仍作为 UI 选择枚举存在，后续可直接收敛为 `NovelSource`。
