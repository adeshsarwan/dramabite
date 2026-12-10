package com.thebes.adkit.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.thebes.adkit.AdKit
import com.thebes.adkit.R
import com.thebes.adkit.core.AdKitTheme
import com.thebes.adkit.core.NativeStyle

internal fun Int.c(): Color = Color(this)

@Composable
internal fun AdKitMaterialTheme(theme: AdKitTheme, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = theme.primary.c(),
            onPrimary = theme.onPrimary.c(),
            background = theme.background.c(),
            onBackground = theme.text.c(),
            surface = theme.background.c(),
            onSurface = theme.text.c(),
        ),
        content = content,
    )
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Reserved space before the ad arrives, so content does not jump under the user's finger. */
private fun reservedHeight(style: NativeStyle): Dp = when (style) {
    NativeStyle.SMALL -> 76.dp
    NativeStyle.MEDIUM -> 250.dp
    NativeStyle.LARGE -> 320.dp
    NativeStyle.FULL -> 0.dp
}

/**
 * Native ad for placement [adKey]. Shows a placeholder while loading, collapses if there is no ad.
 * Changing [adKey] swaps the ad (used on the language screen).
 */
@Composable
fun NativeAdSlot(adKey: String, modifier: Modifier = Modifier, onResult: (Boolean) -> Unit = {}) {
    val activity = LocalContext.current.findActivity() ?: return
    if (!AdKit.canShow(adKey)) {
        LaunchedEffect(adKey) { onResult(false) }
        return
    }
    val style = AdKit.placement(adKey)?.style ?: NativeStyle.MEDIUM
    val theme = AdKit.config.theme
    key(adKey) {
        // 0 = loading, 1 = shown, 2 = no ad
        var state by remember { mutableIntStateOf(0) }
        val boxModifier = if (style == NativeStyle.FULL) modifier.fillMaxSize()
        else modifier.fillMaxWidth().heightIn(min = if (state == 0) reservedHeight(style) else 0.dp)
        if (state != 2) Box(boxModifier, contentAlignment = Alignment.Center) {
            if (state == 0) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(theme.nativeBackground.c(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.adkit_ad_loading), color = theme.nativeTextSecondary.c(), fontSize = 12.sp)
                }
            }
            AndroidView(
                modifier = if (style == NativeStyle.FULL) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                factory = { ctx ->
                    FrameLayout(ctx).also { frame ->
                        // Never let the ad (CTA, video WebView) hold focus: when a pager or lazy list
                        // drops this view mid-layout, Android would move that focus into Compose and
                        // crash ("LayoutNode should be attached to an owner").
                        frame.isFocusable = false
                        frame.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        AdKit.showNative(activity, adKey, frame) { ok ->
                            state = if (ok) 1 else 2
                            onResult(ok)
                        }
                    }
                },
            )
        }
    }
}
