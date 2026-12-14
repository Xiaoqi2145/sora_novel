package com.cyh128.hikari_novel

import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import com.cyh128.hikari_novel.data.repository.LocalLibraryRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BiliNovelTestEntryPoint {
    fun localLibraryRepository(): LocalLibraryRepository
    fun biliNovelRepository(): BiliNovelRepository
}
