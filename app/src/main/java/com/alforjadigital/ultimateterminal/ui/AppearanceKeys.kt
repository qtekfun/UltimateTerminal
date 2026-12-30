// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.alforjadigital.ultimateterminal.R
import com.alforjadigital.ultimateterminal.domain.model.AppSettings
import com.alforjadigital.ultimateterminal.ui.ios.IosSection
import com.alforjadigital.ultimateterminal.ui.ios.IosSpacing

/** The style of the extra keys (Esc, Tab, Ctrl...) with a preview, in the appearance screen. */
@Composable
internal fun KeysSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    IosSection(header = stringResource(R.string.appearance_section_keys)) {
        ExtraKeyStylePicker(
            settings,
            onStyle = { style ->
                update { it.copy(appearance = it.appearance.copy(extraKeyStyle = style)) }
            },
            modifier = Modifier.padding(IosSpacing.md)
        )
    }
}
