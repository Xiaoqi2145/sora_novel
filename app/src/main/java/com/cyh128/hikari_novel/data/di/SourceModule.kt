package com.cyh128.hikari_novel.data.di

import com.cyh128.hikari_novel.data.source.BiliNovelProvider
import com.cyh128.hikari_novel.data.repository.BookshelfRemote
import com.cyh128.hikari_novel.data.repository.BookshelfRepository
import com.cyh128.hikari_novel.data.repository.BookshelfSnapshotStore
import com.cyh128.hikari_novel.data.repository.RemoteBookshelfRepository
import com.cyh128.hikari_novel.data.repository.RemoteBookshelfSnapshotStore
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.NovelProvider
import com.cyh128.hikari_novel.data.source.NovelProviderRegistry
import com.cyh128.hikari_novel.data.source.NovelSourceRegistry
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.SourceUrlResolver
import com.cyh128.hikari_novel.data.source.remote.Wenku8SourceUrlResolver
import com.cyh128.hikari_novel.data.source.remote.BiliSourceUrlResolver
import com.cyh128.hikari_novel.data.source.remote.SiteClient
import com.cyh128.hikari_novel.data.source.remote.SiteClientAdapter
import com.cyh128.hikari_novel.data.source.Wenku8NovelProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SourceModule {
    @Binds
    abstract fun bindWenku8BookshelfRemote(repository: Wenku8Repository): BookshelfRemote

    @Binds
    abstract fun bindBookshelfSnapshotStore(repository: BookshelfRepository): BookshelfSnapshotStore

    @Binds
    abstract fun bindRemoteBookshelfSnapshotStore(
        repository: RemoteBookshelfRepository
    ): RemoteBookshelfSnapshotStore

    @Binds
    @IntoSet
    abstract fun bindWenku8Provider(provider: Wenku8NovelProvider): NovelProvider

    @Binds
    @IntoSet
    abstract fun bindBiliProvider(provider: BiliNovelProvider): NovelProvider

    @Binds
    @Singleton
    abstract fun bindRegistry(registry: NovelSourceRegistry): NovelProviderRegistry

    @Binds
    @Singleton
    abstract fun bindFeatureRegistry(registry: NovelSourceRegistry): ProviderFeatureRegistry

    @Binds
    @IntoSet
    abstract fun bindWenku8UrlResolver(resolver: Wenku8SourceUrlResolver): SourceUrlResolver

    @Binds
    @IntoSet
    abstract fun bindBiliUrlResolver(resolver: BiliSourceUrlResolver): SourceUrlResolver

    @Binds
    @Singleton
    abstract fun bindSiteClient(adapter: SiteClientAdapter): SiteClient
}
