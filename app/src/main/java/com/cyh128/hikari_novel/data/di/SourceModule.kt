package com.cyh128.hikari_novel.data.di

import com.cyh128.hikari_novel.data.source.BiliNovelProvider
import com.cyh128.hikari_novel.data.source.NovelProvider
import com.cyh128.hikari_novel.data.source.NovelProviderRegistry
import com.cyh128.hikari_novel.data.source.NovelSourceRegistry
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
    @IntoSet
    abstract fun bindWenku8Provider(provider: Wenku8NovelProvider): NovelProvider

    @Binds
    @IntoSet
    abstract fun bindBiliProvider(provider: BiliNovelProvider): NovelProvider

    @Binds
    @Singleton
    abstract fun bindRegistry(registry: NovelSourceRegistry): NovelProviderRegistry
}
