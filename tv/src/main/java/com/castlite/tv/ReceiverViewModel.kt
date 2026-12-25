package com.castlite.tv

import android.app.Application
import android.content.Intent
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import com.castlite.tv.ambient.AmbientStore
import com.castlite.tv.browse.PhoneBrowser
import com.castlite.tv.mirror.MirrorState
import com.castlite.tv.playback.PlaybackEngine
import com.castlite.updater.AppUpdater
import com.castlite.updater.UpdateState
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Thin bridge between the TV screens and the always-on [ReceiverRuntime]. */
class ReceiverViewModel(app: Application) : AndroidViewModel(app) {

    val engine: PlaybackEngine get() = ReceiverRuntime.engine
    val info: StateFlow<ReceiverInfoState> get() = ReceiverRuntime.info
    val mirror: StateFlow<MirrorState> get() = ReceiverRuntime.mirror.state
    val updater: AppUpdater = (app as CastLiteTvApp).updater
    val browser: PhoneBrowser get() = ReceiverRuntime.browser
    val ambientStore: AmbientStore get() = ReceiverRuntime.ambientStore

    private val _ambient = MutableStateFlow(false)
    /** The idle screen has been left alone for a while: show the big wandering clock. */
    val ambient: StateFlow<Boolean> = _ambient.asStateFlow()
    @Volatile private var lastInputMs = System.currentTimeMillis()

    init {
        // Playback ended with the phone's list open: show it with fresh positions.
        viewModelScope.launch {
            engine.ui.map { it.isIdle }.distinctUntilChanged().drop(1).collect { idle -> if (idle && browser.ui.value.open) browser.refresh() }
        }
        viewModelScope.launch {
            while (isActive) {
                if (ReceiverRuntime.activityVisible.value && engine.ui.value.isIdle && !_ambient.value && !browser.ui.value.open) browser.check()
                delay(20_000)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(5_000)
                val idle = engine.ui.value.item == null && !mirror.value.active && !browser.ui.value.open
                val now = System.currentTimeMillis()
                if (!idle) {
                    // Back from a cast: show the connect screen first, ambient later.
                    lastInputMs = now
                    _ambient.value = false
                } else if (!_ambient.value && now - lastInputMs > AMBIENT_AFTER_MS) {
                    _ambient.value = true
                }
            }
        }
    }

    /** A remote key was pressed. Returns true if it only woke the screen from ambient mode. */
    fun onUserInput(): Boolean {
        lastInputMs = System.currentTimeMillis()
        if (!_ambient.value) return false
        _ambient.value = false
        return engine.ui.value.isIdle // a cast that just started: the key is meant for it
    }

    fun onScreenVisible() {
        onUserInput()
        ReceiverService.start(getApplication())
        ReceiverRuntime.start() // idempotent; works even if a TV refuses the background service
        ReceiverRuntime.activityVisible.value = true
        updater.onForeground()
        refreshAddress()
    }

    fun onScreenHidden() {
        ReceiverRuntime.onActivityHidden()
        updater.onBackground()
    }

    fun refreshAddress() = ReceiverRuntime.refreshAddress()

    fun handleKey(event: KeyEvent): Boolean {
        if (mirror.value.active) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) ReceiverRuntime.mirror.disconnect()
                return true
            }
            return false
        }
        if (engine.handleKey(event)) return true
        if (engine.ui.value.isIdle && browser.ui.value.open) {
            // Volume and power keys still go to the TV.
            return if (event.action == KeyEvent.ACTION_DOWN) browser.handleKey(event.keyCode) else event.keyCode in BROWSE_KEYS
        }
        return false
    }

    /**
     * OK pressed on the idle screen: act on a pending update, browse the linked phone, or
     * check for an update now.
     * Returns a settings screen to open (to allow installing updates), or null.
     */
    fun onIdleOk(): Intent? = when (updater.state.value) {
        is UpdateState.NeedsPermission -> updater.permissionSettingsIntent()
        is UpdateState.ReadyToInstall -> { updater.installIfReady(userInitiated = true); null }
        is UpdateState.Downloading, is UpdateState.Installing, UpdateState.Checking -> null
        else -> {
            if (browser.ui.value.reachable) browser.open() else updater.check(userInitiated = true)
            null
        }
    }

    private companion object {
        const val AMBIENT_AFTER_MS = 2 * 60_000L
        val BROWSE_KEYS = setOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        )
    }
}
