// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.data.backup

import com.alforjadigital.ultimateterminal.domain.repository.DistroRepository
import com.alforjadigital.ultimateterminal.domain.repository.LayoutRepository
import com.alforjadigital.ultimateterminal.domain.repository.ProfileRepository
import com.alforjadigital.ultimateterminal.domain.repository.SettingsRepository
import com.alforjadigital.ultimateterminal.domain.repository.SshHostRepository
import com.alforjadigital.ultimateterminal.domain.ssh.SshKeyStore
import javax.inject.Inject

/** Everything a backup reads from or writes to, apart from the files. */
class BackupRepositories @Inject constructor(
    val settings: SettingsRepository,
    val profiles: ProfileRepository,
    val layouts: LayoutRepository,
    val hosts: SshHostRepository,
    val distros: DistroRepository,
    val keys: SshKeyStore
)
