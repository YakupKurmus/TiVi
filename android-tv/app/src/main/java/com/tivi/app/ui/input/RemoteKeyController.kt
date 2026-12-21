package com.tivi.app.ui.input

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Minimalistische 6-Tasten-Fernbedienungs-Steuerung im TiviMate-Stil:
 * UP, DOWN, LEFT, RIGHT, OK, BACK
 *
 * Regeln:
 * - Long Press (> 500 ms) löst sofort aus und verhindert zuverlässig das Short-Press-Event beim Loslassen.
 * - Double Press (innerhalb von 280 ms) wird für OK und BACK unterstützt, wenn ein onDoublePress-Handler gesetzt ist.
 */
enum class SixKey {
    UP, DOWN, LEFT, RIGHT, OK, BACK;

    companion object {
        fun fromKeyCode(keyCode: Int): SixKey? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> OK
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_DEL -> BACK
            else -> null
        }
    }
}

data class SixKeyHandlers(
    val onUpShort: (() -> Boolean)? = null,
    val onUpLong: (() -> Boolean)? = null,
    val onDownShort: (() -> Boolean)? = null,
    val onLeftShort: (() -> Boolean)? = null,
    val onLeftLong: (() -> Boolean)? = null,
    val onRightShort: (() -> Boolean)? = null,
    val onRightLong: (() -> Boolean)? = null,
    val onOkShort: (() -> Boolean)? = null,
    val onOkDouble: (() -> Boolean)? = null,
    val onOkLong: (() -> Boolean)? = null,
    val onBackShort: (() -> Boolean)? = null,
    val onBackDouble: (() -> Boolean)? = null,
    val onBackLong: (() -> Boolean)? = null
)

class RemoteKeyDetector(
    private val scope: CoroutineScope,
    private val longPressTimeoutMs: Long = 500L,
    private val doublePressWindowMs: Long = 280L
) {
    private val longPressJobs = mutableMapOf<SixKey, Job>()
    private val doublePressJobs = mutableMapOf<SixKey, Job>()
    private val longPressTriggered = mutableSetOf<SixKey>()
    private val pendingDouble = mutableSetOf<SixKey>()

    fun handleKeyEvent(nativeEvent: KeyEvent, handlers: SixKeyHandlers): Boolean {
        val key = SixKey.fromKeyCode(nativeEvent.keyCode) ?: return false

        when (nativeEvent.action) {
            KeyEvent.ACTION_DOWN -> {
                val hasLong = hasLongHandler(key, handlers)
                if (nativeEvent.repeatCount == 0) {
                    longPressTriggered.remove(key)
                    if (hasLong) {
                        longPressJobs[key]?.cancel()
                        longPressJobs[key] = scope.launch {
                            delay(longPressTimeoutMs)
                            longPressTriggered.add(key)
                            dispatchLong(key, handlers)
                        }
                        return true // Intercept down so FocusManager doesn't prematurely consume before release/long-press
                    }
                } else {
                    // Key repeat while held
                    if (hasLong) {
                        if (key !in longPressTriggered && nativeEvent.isLongPress) {
                            longPressJobs[key]?.cancel()
                            longPressTriggered.add(key)
                            dispatchLong(key, handlers)
                        }
                        return true
                    }
                }
                return false
            }

            KeyEvent.ACTION_UP -> {
                longPressJobs.remove(key)?.cancel()

                // Guarantee: Long Press NEVER triggers Short Press on release
                if (longPressTriggered.remove(key)) {
                    return true
                }

                val hasDouble = hasDoubleHandler(key, handlers)
                val hasShort = hasShortHandler(key, handlers)

                if (hasDouble) {
                    if (key in pendingDouble) {
                        pendingDouble.remove(key)
                        doublePressJobs.remove(key)?.cancel()
                        return dispatchDouble(key, handlers)
                    } else {
                        pendingDouble.add(key)
                        doublePressJobs[key]?.cancel()
                        doublePressJobs[key] = scope.launch {
                            delay(doublePressWindowMs)
                            if (pendingDouble.remove(key)) {
                                dispatchShort(key, handlers)
                            }
                        }
                        return true
                    }
                }

                if (hasShort) {
                    return dispatchShort(key, handlers)
                }
                return false
            }
        }
        return false
    }

    fun cancelAll() {
        longPressJobs.values.forEach { it.cancel() }
        longPressJobs.clear()
        doublePressJobs.values.forEach { it.cancel() }
        doublePressJobs.clear()
        longPressTriggered.clear()
        pendingDouble.clear()
    }

    private fun hasShortHandler(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.UP -> h.onUpShort != null
        SixKey.DOWN -> h.onDownShort != null
        SixKey.LEFT -> h.onLeftShort != null
        SixKey.RIGHT -> h.onRightShort != null
        SixKey.OK -> h.onOkShort != null
        SixKey.BACK -> h.onBackShort != null
    }

    private fun hasDoubleHandler(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.OK -> h.onOkDouble != null
        SixKey.BACK -> h.onBackDouble != null
        else -> false
    }

    private fun hasLongHandler(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.UP -> h.onUpLong != null
        SixKey.DOWN -> false
        SixKey.LEFT -> h.onLeftLong != null
        SixKey.RIGHT -> h.onRightLong != null
        SixKey.OK -> h.onOkLong != null
        SixKey.BACK -> h.onBackLong != null
    }

    private fun dispatchShort(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.UP -> h.onUpShort?.invoke() ?: false
        SixKey.DOWN -> h.onDownShort?.invoke() ?: false
        SixKey.LEFT -> h.onLeftShort?.invoke() ?: false
        SixKey.RIGHT -> h.onRightShort?.invoke() ?: false
        SixKey.OK -> h.onOkShort?.invoke() ?: false
        SixKey.BACK -> h.onBackShort?.invoke() ?: false
    }

    private fun dispatchDouble(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.OK -> h.onOkDouble?.invoke() ?: false
        SixKey.BACK -> h.onBackDouble?.invoke() ?: false
        else -> false
    }

    private fun dispatchLong(key: SixKey, h: SixKeyHandlers): Boolean = when (key) {
        SixKey.UP -> h.onUpLong?.invoke() ?: false
        SixKey.LEFT -> h.onLeftLong?.invoke() ?: false
        SixKey.RIGHT -> h.onRightLong?.invoke() ?: false
        SixKey.OK -> h.onOkLong?.invoke() ?: false
        SixKey.BACK -> h.onBackLong?.invoke() ?: false
        SixKey.DOWN -> false
    }
}

@Composable
fun rememberRemoteKeyDetector(): RemoteKeyDetector {
    val scope = rememberCoroutineScope()
    val detector = remember(scope) { RemoteKeyDetector(scope) }
    DisposableEffect(detector) {
        onDispose { detector.cancelAll() }
    }
    return detector
}

fun Modifier.sixKeyControls(
    detector: RemoteKeyDetector,
    handlers: SixKeyHandlers
): Modifier = this.onPreviewKeyEvent { keyEvent ->
    detector.handleKeyEvent(keyEvent.nativeKeyEvent, handlers)
}
