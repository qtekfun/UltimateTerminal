// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.di

import com.alforjadigital.ultimateterminal.BuildConfig
import com.alforjadigital.ultimateterminal.data.backup.BackupExporter
import com.alforjadigital.ultimateterminal.data.backup.BackupRepositories
import com.alforjadigital.ultimateterminal.data.backup.BackupRestorer
import com.alforjadigital.ultimateterminal.data.rootfs.TarGzExtractor
import com.alforjadigital.ultimateterminal.domain.backup.StreamRootfsExtractor
import com.alforjadigital.ultimateterminal.domain.repository.FileSystemRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher

@Module
@InstallIn(SingletonComponent::class)
object BackupModule {
    @Provides
    @Singleton
    fun backupExporter(
        repositories: BackupRepositories,
        fileSystem: FileSystemRepository,
        @IoDispatcher io: CoroutineDispatcher
    ) = BackupExporter(repositories, fileSystem, BuildConfig.VERSION_NAME, io)

    @Provides
    @Singleton
    fun streamExtractor(
        fileSystem: FileSystemRepository,
        @IoDispatcher io: CoroutineDispatcher
    ): StreamRootfsExtractor = TarGzExtractor(fileSystem, io)

    @Provides
    @Singleton
    fun backupRestorer(
        repositories: BackupRepositories,
        fileSystem: FileSystemRepository,
        extractor: StreamRootfsExtractor,
        @IoDispatcher io: CoroutineDispatcher
    ) = BackupRestorer(repositories, fileSystem, extractor, io)
}
