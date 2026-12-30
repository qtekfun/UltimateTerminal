// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.di

import com.alforjadigital.ultimateterminal.data.repository.RoomDistroRepository
import com.alforjadigital.ultimateterminal.data.repository.RoomLayoutRepository
import com.alforjadigital.ultimateterminal.data.repository.RoomProfileRepository
import com.alforjadigital.ultimateterminal.data.repository.RoomSettingsRepository
import com.alforjadigital.ultimateterminal.data.repository.RoomSshHostRepository
import com.alforjadigital.ultimateterminal.domain.repository.DistroRepository
import com.alforjadigital.ultimateterminal.domain.repository.LayoutRepository
import com.alforjadigital.ultimateterminal.domain.repository.ProfileRepository
import com.alforjadigital.ultimateterminal.domain.repository.SettingsRepository
import com.alforjadigital.ultimateterminal.domain.repository.SshHostRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun distros(impl: RoomDistroRepository): DistroRepository

    @Binds
    @Singleton
    abstract fun profiles(impl: RoomProfileRepository): ProfileRepository

    @Binds
    @Singleton
    abstract fun layouts(impl: RoomLayoutRepository): LayoutRepository

    @Binds
    @Singleton
    abstract fun sshHosts(impl: RoomSshHostRepository): SshHostRepository

    @Binds
    @Singleton
    abstract fun settings(impl: RoomSettingsRepository): SettingsRepository
}
