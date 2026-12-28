// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.domain.ssh

import com.alforjadigital.ultimateterminal.domain.Outcome
import com.alforjadigital.ultimateterminal.domain.getOrNull
import com.alforjadigital.ultimateterminal.domain.model.Distro
import com.alforjadigital.ultimateterminal.domain.model.DistroState
import com.alforjadigital.ultimateterminal.domain.model.FsPath
import com.alforjadigital.ultimateterminal.domain.model.SshHost
import com.alforjadigital.ultimateterminal.domain.repository.DistroRepository
import com.alforjadigital.ultimateterminal.domain.repository.SecretFileStore
import com.alforjadigital.ultimateterminal.domain.repository.SshHostRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Random hexadecimal text; faked in tests so file names are predictable. */
fun interface TokenSource {
    fun hex(byteCount: Int): String
}

/**
 * Everything needed to open the connection in a tab: the distro to run in and the command inside
 * it. [cleanup] removes the key file the plan materialized; call it when the session ends.
 */
class SshLaunchPlan(
    val distro: Distro,
    val guestCommand: List<String>,
    val cleanup: suspend () -> Unit
) {
    override fun toString(): String = "SshLaunchPlan(distro=${distro.id})"
}

/**
 * A passphrase typed to unlock a protected key for one connection. [remember] keeps it in memory
 * for a while (see [PassphraseCache]) so that reconnecting does not ask again. The caller owns
 * [passphrase] and wipes it; the connector only reads it.
 */
class KeyUnlock(val passphrase: CharArray, val remember: Boolean) {
    override fun toString(): String = "KeyUnlock(remember=$remember)"
}

/**
 * Prepares a one-touch connection to a saved host.
 *
 * A key that is protected by a passphrase is opened here with the one the user types (or the one
 * the cache still holds); without it the result is [SshError.PassphraseRequired]. The private key is
 * decrypted only here and written to a file inside the distro's `/tmp`, readable
 * by the app alone, because `ssh -i` needs a file. The file lives as long as the session and is
 * removed when it ends; any left behind by a crash is removed the next time a connection starts.
 * DECISIONS.md (D-T14) says what this does and does not protect against.
 */
class SshConnector(
    private val hosts: SshHostRepository,
    private val distros: DistroRepository,
    private val keys: SshKeyStore,
    private val files: SecretFileStore,
    private val tokens: TokenSource,
    private val unlocks: PassphraseCache = PassphraseCache(),
    private val cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val live = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** [unlock] is the passphrase the user just typed, if the host's key asked for one. */
    suspend fun prepare(hostId: Long, unlock: KeyUnlock? = null): SshResult<SshLaunchPlan> {
        val host = hosts.get(hostId)
        val distro = host?.let { chooseDistro(it) }
        return when {
            host == null -> SshResult.Failure(SshError.HostNotFound)
            distro == null -> SshResult.Failure(SshError.NoDistro)
            else -> plan(host, distro, unlock)
        }
    }

    private suspend fun chooseDistro(host: SshHost): Distro? {
        val wanted = host.distroId?.let { distros.get(it) } ?: distros.getDefault()
        return wanted?.takeIf { it.state == DistroState.READY }
    }

    private suspend fun plan(
        host: SshHost,
        distro: Distro,
        unlock: KeyUnlock?
    ): SshResult<SshLaunchPlan> {
        val tmp = distro.directory.child(TMP).getOrNull()
        removeStaleKeys(tmp)
        val alias = host.keyAlias
        val materialized = if (alias == null) {
            SshResult.Success(null)
        } else if (tmp == null) {
            SshResult.Failure(SshError.Storage("no temporary directory"))
        } else {
            materialize(alias, tmp, unlock)
        }
        return materialized.flatMap { key ->
            val guestPath = key?.let { "/$TMP/${it.name}" }
            when (val command = SshCommand.build(host, guestPath)) {
                is SshResult.Failure -> {
                    key?.let { release(it) }
                    command
                }

                is SshResult.Success -> SshResult.Success(
                    SshLaunchPlan(distro, command.value) { key?.let { release(it) } }
                )
            }
        }
    }

    private suspend fun materialize(
        alias: String,
        tmp: FsPath,
        unlock: KeyUnlock?
    ): SshResult<KeyFile> {
        val name = "$KEY_PREFIX${tokens.hex(TOKEN_BYTES)}"
        val path = tmp.child(name).getOrNull()
        val text = keys.privateKey(alias).flatMap { stored -> open(alias, stored, unlock) }
        return when {
            path == null -> SshResult.Failure(SshError.Invalid("keyPath"))

            text is SshResult.Failure -> text

            text is SshResult.Success -> {
                val bytes = text.value.toByteArray(Charsets.UTF_8)
                when (files.write(path, bytes, ownerOnly = true)) {
                    is Outcome.Failure -> SshResult.Failure(
                        SshError.Storage("cannot write the key file")
                    )

                    is Outcome.Success -> {
                        live += name
                        SshResult.Success(KeyFile(name, path))
                    }
                }.also { bytes.fill(0) }
            }

            else -> SshResult.Failure(SshError.KeyNotFound)
        }
    }

    // The key as the plain OpenSSH text `ssh -i` reads. A protected key is decrypted with the typed
    // passphrase or the remembered one; a wrong one is forgotten so it is not tried again.
    private suspend fun open(alias: String, stored: String, unlock: KeyUnlock?): SshResult<String> {
        val typed = unlock?.passphrase?.takeIf { it.isNotEmpty() }?.let(Passphrases::toBytes)
        val passphrase = typed ?: unlocks.recall(alias)
        return try {
            when {
                !OpenSshKeyFormat.isProtected(stored) -> SshResult.Success(stored)

                passphrase == null -> SshResult.Failure(SshError.PassphraseRequired)

                else -> decrypt(
                    alias,
                    stored,
                    passphrase,
                    remember =
                        typed != null && unlock.remember
                )
            }
        } finally {
            passphrase?.fill(0)
        }
    }

    private suspend fun decrypt(
        alias: String,
        stored: String,
        passphrase: ByteArray,
        remember: Boolean
    ): SshResult<String> = when (
        val parsed = withContext(cpuDispatcher) {
            OpenSshKeyFormat.parsePrivate(stored, passphrase)
        }
    ) {
        is SshResult.Failure -> {
            if (parsed.error == SshError.WrongPassphrase) unlocks.forget(alias)
            parsed
        }

        is SshResult.Success -> {
            if (remember) unlocks.remember(alias, passphrase)
            SshResult.Success(OpenSshKeyFormat.encodePrivate(parsed.value, ""))
        }
    }

    private suspend fun release(file: KeyFile) {
        files.delete(file.path)
        live -= file.name
    }

    private suspend fun removeStaleKeys(tmp: FsPath?) {
        val names = tmp?.let { files.listNames(it).getOrNull() }.orEmpty()
        names.filter { it.startsWith(KEY_PREFIX) && it !in live }.forEach { name ->
            tmp?.child(name)?.getOrNull()?.let { files.delete(it) }
        }
    }

    private class KeyFile(val name: String, val path: FsPath)

    private companion object {
        const val TMP = "tmp"
        const val KEY_PREFIX = ".ut-ssh-"
        const val TOKEN_BYTES = 8
    }
}
