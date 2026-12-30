// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.di

import android.content.Context
import com.alforjadigital.ultimateterminal.data.proot.DistroLaunchFactory
import com.alforjadigital.ultimateterminal.data.proot.FakeProcSource
import com.alforjadigital.ultimateterminal.data.proot.ProotCommandBuilder
import com.alforjadigital.ultimateterminal.data.proot.ResolvConfSource
import com.alforjadigital.ultimateterminal.data.ssh.AesGcmSecretBox
import com.alforjadigital.ultimateterminal.data.ssh.FileSshKeyStore
import com.alforjadigital.ultimateterminal.data.ssh.JcaSshKeyGenerator
import com.alforjadigital.ultimateterminal.data.storage.NioSecretFileStore
import com.alforjadigital.ultimateterminal.domain.repository.DistroRepository
import com.alforjadigital.ultimateterminal.domain.repository.FileSystemRepository
import com.alforjadigital.ultimateterminal.domain.repository.SecretFileStore
import com.alforjadigital.ultimateterminal.domain.repository.SshHostRepository
import com.alforjadigital.ultimateterminal.domain.ssh.PassphraseCache
import com.alforjadigital.ultimateterminal.domain.ssh.SecretBox
import com.alforjadigital.ultimateterminal.domain.ssh.SshConnector
import com.alforjadigital.ultimateterminal.domain.ssh.SshKeyGenerator
import com.alforjadigital.ultimateterminal.domain.ssh.SshKeyService
import com.alforjadigital.ultimateterminal.domain.ssh.SshKeyStore
import com.alforjadigital.ultimateterminal.domain.ssh.TokenSource
import com.alforjadigital.ultimateterminal.security.KeystoreSecretKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.nio.file.Files
import java.security.SecureRandom
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/** Wires SSH hosts and keys, and the proot launch that runs `ssh` in a distro. */
@Module
@InstallIn(SingletonComponent::class)
object SshModule {
    @Provides
    @Singleton
    fun secretFiles(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher
    ): SecretFileStore {
        // The same root as the file system repository: key blobs and the distros share a backup.
        val root = context.filesDir.toPath().resolve("storage")
        Files.createDirectories(root)
        return NioSecretFileStore(root, io)
    }

    @Provides
    @Singleton
    fun secretBox(): SecretBox = AesGcmSecretBox { KeystoreSecretKey.get() }

    @Provides
    @Singleton
    fun tokens(): TokenSource {
        val random = SecureRandom()
        return TokenSource { count ->
            ByteArray(count).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        }
    }

    @Provides
    @Singleton
    fun keyStore(files: SecretFileStore, box: SecretBox, tokens: TokenSource): SshKeyStore =
        FileSshKeyStore(files, box, tokens)

    @Provides
    @Singleton
    fun keyGenerator(): SshKeyGenerator = JcaSshKeyGenerator()

    @Provides
    @Singleton
    fun passphraseCache(): PassphraseCache = PassphraseCache()

    @Provides
    @Singleton
    fun keyService(
        store: SshKeyStore,
        generator: SshKeyGenerator,
        hosts: SshHostRepository,
        unlocks: PassphraseCache
    ): SshKeyService = SshKeyService(store, generator, hosts, unlocks = unlocks)

    @Provides
    @Singleton
    @Suppress("LongParameterList") // a provider only lists what the class needs
    fun connector(
        hosts: SshHostRepository,
        distros: DistroRepository,
        keys: SshKeyStore,
        files: SecretFileStore,
        tokens: TokenSource,
        unlocks: PassphraseCache
    ): SshConnector = SshConnector(hosts, distros, keys, files, tokens, unlocks)

    @Provides
    @Singleton
    fun launchFactory(
        @ApplicationContext context: Context,
        fileSystem: FileSystemRepository,
        dns: ResolvConfSource,
        fakeProc: FakeProcSource,
        @IoDispatcher io: CoroutineDispatcher
    ): DistroLaunchFactory {
        // proot's temporary files need a private directory; /tmp does not exist on Android.
        val tmp = context.cacheDir.toPath().resolve("proot-tmp")
        Files.createDirectories(tmp)
        val proot = ProotCommandBuilder(context.applicationInfo.nativeLibraryDir, tmp.toString())
        return DistroLaunchFactory(
            proot,
            fileSystem,
            dns,
            CoroutineScope(SupervisorJob() + io),
            fakeProc
        )
    }
}
