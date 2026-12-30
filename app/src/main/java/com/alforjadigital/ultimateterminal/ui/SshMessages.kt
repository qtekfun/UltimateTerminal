// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alforjadigital.ultimateterminal.R
import com.alforjadigital.ultimateterminal.domain.DomainError
import com.alforjadigital.ultimateterminal.domain.ssh.SshError
import com.alforjadigital.ultimateterminal.ssh.PassphraseChange
import com.alforjadigital.ultimateterminal.ssh.SshMessage

@StringRes
private fun SshError.messageRes(): Int = when (this) {
    is SshError.Invalid -> R.string.ssh_err_invalid

    SshError.UnsupportedKeyFormat -> R.string.ssh_err_format

    SshError.EncryptedKey -> R.string.ssh_err_encrypted

    SshError.CorruptKey -> R.string.ssh_err_corrupt

    is SshError.UnsupportedKeyType -> R.string.ssh_err_key_type

    is SshError.NameTaken -> R.string.ssh_err_name_taken

    SshError.KeyNotFound -> R.string.ssh_err_key_missing

    is SshError.KeyInUse -> R.string.ssh_err_key_in_use

    SshError.HostNotFound -> R.string.ssh_err_host_missing

    SshError.NoDistro -> R.string.ssh_err_no_distro

    SshError.PassphraseRequired, SshError.WrongPassphrase, is SshError.PassphraseTooShort ->
        passphraseMessageRes()

    is SshError.Storage -> R.string.ssh_err_storage
}

@StringRes
private fun SshError.passphraseMessageRes(): Int = when (this) {
    SshError.WrongPassphrase -> R.string.ssh_err_wrong_passphrase
    is SshError.PassphraseTooShort -> R.string.ssh_err_passphrase_short
    else -> R.string.ssh_err_passphrase_required
}

@Composable
private fun SshError.messageText(): String = when (this) {
    is SshError.PassphraseTooShort -> stringResource(R.string.ssh_err_passphrase_short, minimum)
    else -> stringResource(messageRes())
}

@StringRes
private fun DomainError.hostMessageRes(): Int = when (this) {
    is DomainError.NameTaken -> R.string.ssh_err_host_name_taken
    is DomainError.InvalidName, is DomainError.InvalidValue -> R.string.ssh_err_host_invalid
    else -> R.string.err_action
}

@Composable
internal fun SshMessage.text(): String = when (this) {
    is SshMessage.KeyAdded -> stringResource(R.string.ssh_msg_key_added, name)

    is SshMessage.Failed -> error.messageText()

    is SshMessage.HostFailed -> stringResource(error.hostMessageRes())

    SshMessage.PrivateKeySaved -> stringResource(R.string.ssh_msg_private_saved)

    is SshMessage.PassphraseUpdated -> stringResource(
        when (change) {
            PassphraseChange.SET -> R.string.ssh_msg_passphrase_set
            PassphraseChange.CHANGED -> R.string.ssh_msg_passphrase_changed
            PassphraseChange.REMOVED -> R.string.ssh_msg_passphrase_removed
        }
    )

    SshMessage.PublicKeyCopied -> stringResource(R.string.ssh_msg_public_copied)
}
