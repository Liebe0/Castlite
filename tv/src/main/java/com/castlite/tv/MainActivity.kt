package com.castlite.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.castlite.tv.ui.ReceiverApp
import com.castlite.tv.ui.TvTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Receiver screen. The receiver itself (API on port 8766, mDNS, player, mirroring) runs
 * in [ReceiverService] and opens this activity when the phone starts casting.
 */
class MainActivity : ComponentActivity() {

    private val vm: ReceiverViewModel by viewModels()
    private var swallowKeyUp: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TvTheme {
                ReceiverApp(vm)
            }
        }
        // Keep the screen awake while something is playing.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(vm.engine.ui, vm.mirror) { ui, mirror -> ui.isIdle && !mirror.active }.collect { idle ->
                    if (idle) {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onScreenVisible()
    }

    override fun onStop() {
        // The receiver keeps listening in the background (ReceiverService); only what
        // needs the screen stops.
        vm.onScreenHidden()
        super.onStop()
    }

    /**
     * Remote and media keys go to the player first; unhandled ones (e.g. Back when idle)
     * behave normally. Overriding dispatchKeyEvent (rather than onKeyDown) sees keys before
     * Compose's focus system can swallow D-pad presses. Lint flags ComponentActivity's
     * override as restricted, but overriding the platform method is supported.
     */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The first key in ambient mode only wakes the screen (its release is swallowed too).
        if (event.action == KeyEvent.ACTION_DOWN && vm.onUserInput() && event.keyCode !in VOLUME_KEYS) {
            swallowKeyUp = event.keyCode
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == swallowKeyUp) {
            swallowKeyUp = null
            return true
        }
        if (vm.handleKey(event)) return true
        // On the idle screen, OK acts on a pending app update (allow / install / retry).
        if (event.action == KeyEvent.ACTION_DOWN && vm.engine.ui.value.isIdle &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            vm.onIdleOk()?.let { intent ->
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    // Some TVs hide this screen; fall back to the app's own settings page.
                    runCatching {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        val VOLUME_KEYS = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
    }
}
