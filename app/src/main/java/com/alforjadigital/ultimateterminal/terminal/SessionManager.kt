// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.terminal

import android.content.Context
import com.alforjadigital.ultimateterminal.data.proot.ProotSessionPlanner
import com.alforjadigital.ultimateterminal.domain.model.DistroState
import com.alforjadigital.ultimateterminal.domain.repository.DistroRepository
import com.alforjadigital.ultimateterminal.domain.repository.SettingsRepository
import com.alforjadigital.ultimateterminal.domain.session.PaneEditor
import com.alforjadigital.ultimateterminal.domain.session.SessionController
import com.alforjadigital.ultimateterminal.domain.session.SessionId
import com.alforjadigital.ultimateterminal.domain.session.SessionLaunch
import com.alforjadigital.ultimateterminal.domain.session.Sessions
import com.alforjadigital.ultimateterminal.domain.settings.ScrollbackChoices
import com.alforjadigital.ultimateterminal.domain.terminal.TerminalLayout
import com.alforjadigital.ultimateterminal.domain.theme.TerminalColorScheme
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The one place that owns the terminal sessions. It lives as long as the process, not as long as an
 * activity, so a shell survives the activity being recreated or closed while the foreground service
 * keeps the process alive. Use it from the main thread only.
 */
@Singleton
class SessionManager @Inject constructor(
    @ApplicationContext context: Context,
    planner: ProotSessionPlanner,
    private val distros: DistroRepository,
    settings: SettingsRepository
) {
    // The emulator library delivers its callbacks on the main thread, so everything starts there.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val factory = AndroidSessionFactory(
        context,
        planner,
        { distroOf(it) },
        { controller.openingOf(it) },
        scope,
        // Read when a shell starts, so a change in Settings reaches the tabs opened afterwards.
        { ScrollbackChoices.forEmulator(settings.observe().first().defaultScrollbackLines) }
    )
    private val controller: SessionController = SessionController(
        factory,
        ServiceLauncher(context),
        onEmpty = { AppTaskFinisher(context).finishAll() }
    )

    val state: StateFlow<Sessions> get() = controller.state

    /** What the tab bar edits the sessions through. */
    val editor: PaneEditor get() = controller

    /**
     * The host of the active session, emitted again when the active session changes and when its
     * host is registered: the state names a new tab before its host exists, and looking the host up
     * only then left a new tab blank until something else changed (found on a Pixel 8).
     */
    val activeHost: Flow<TerminalSessionHost?> =
        factory.hosts.follow(controller.state.map { it.activeId })

    /** Goes up whenever a host is registered or removed: whoever reads [hostOf] reads again. */
    val hostChanges: StateFlow<Int> get() = factory.hosts.changes

    fun currentHost(): TerminalSessionHost? = factory.host(controller.state.value.activeId)

    /** The host of any session, which a pane of a split tab draws. */
    fun hostOf(id: SessionId): TerminalSessionHost? = factory.host(id)

    /** The distro a session was opened in, read from the state published before its shell starts. */
    private val distroOf: (SessionId) -> Long? = { id ->
        controller.state.value.items.firstOrNull { it.id == id }?.distroId
    }

    /**
     * Opens a tab in the default distro if it is ready, else in Android's shell: what the app does
     * when it starts and when the notification asks for a new session. With [onlyIfEmpty] it opens
     * nothing if a session exists by then (RF-13b).
     */
    fun newDefaultSession(onlyIfEmpty: Boolean = false) {
        scope.launch {
            val ready = distros.getDefault()?.takeIf { it.state == DistroState.READY }
            // Checked after the distro is known, so the first layout and a resume open one tab, not two.
            if (onlyIfEmpty && controller.state.value.items.isNotEmpty()) return@launch
            controller.newSession(ready?.id)
        }
    }

    fun newSession(distroId: Long? = null): SessionId = controller.newSession(distroId)

    /** Opens a tab that runs [launch] (for example `ssh` in a distro) instead of the Android shell. */
    fun newSession(distroId: Long?, launch: SessionLaunch): SessionId =
        controller.newSession(distroId, launch)

    fun close(id: SessionId) = controller.close(id)

    /** Ends every shell, stops the service and removes the task: the one shutdown path (D-NOTIF-1). */
    fun shutdownAll() = controller.shutdownAll()

    fun onLayout(layout: TerminalLayout) = controller.onLayout(layout)

    /** Colors of every running shell, and of those started later. */
    fun applyScheme(scheme: TerminalColorScheme) = factory.applyScheme(scheme)

    /**
     * Replaces the active session with a fresh shell (the "restart" of a session that ended), in the
     * same distro. A tab that ran a launch (an `ssh` connection) is not run again: its key file was
     * removed when it ended, so reconnecting goes through the hosts screen. It opens a plain shell of
     * the distro, and if the distro is no longer usable the tab says so (D-T08b-9).
     */
    fun restartActive() {
        val ended = controller.state.value.active ?: return
        // The new shell first: closing the only tab would close the app (RF-13b).
        controller.newSession(ended.distroId)
        controller.close(ended.id)
    }
}
