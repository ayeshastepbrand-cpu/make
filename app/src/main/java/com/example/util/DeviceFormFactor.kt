package com.example.util

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Returns true when running on Android TV / Google TV hardware (Leanback or TV UI mode).
 */
fun Context.isTvDevice(): Boolean {
    val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

@Composable
fun rememberIsTvDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.isTvDevice() }
}

/**
 * Draws a crisp D-pad focus outline around interactive controls so Android TV
 * remote navigation is always unmistakably visible.
 */
fun Modifier.tvFocusOutline(
    enabled: Boolean,
    shape: Shape = RoundedCornerShape(14.dp),
): Modifier = if (!enabled) {
    this
} else {
    composed {
        var isFocused by remember { mutableStateOf(false) }
        val focusColor = MaterialTheme.colorScheme.primary
        this
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .then(
                if (isFocused) {
                    Modifier.border(width = 2.5.dp, color = focusColor, shape = shape)
                } else {
                    Modifier
                }
            )
    }
}
