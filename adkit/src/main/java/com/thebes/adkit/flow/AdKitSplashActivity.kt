package com.thebes.adkit.flow

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.ui.AdKitMaterialTheme
import com.thebes.adkit.ui.NativeAdSlot
import com.thebes.adkit.ui.c
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Splash: load config → consent → start ads → splash native + splash inter → next screen.
 * Host subclasses override [onLoadConfig] (Remote Config) and [onAfterConsent] (permissions).
 */
open class AdKitSplashActivity : ComponentActivity(), AdKitFlowScreen {

    /** Minimum time on splash so the native is actually seen. */
    protected open val minSplashMs: Long = 2_500

    private val nativeKey = mutableStateOf<String?>(null)
    private var started = false

    /** Load Remote Config here and pass the "adkit" JSON to AdKit.applyRemoteConfig. */
    protected open suspend fun onLoadConfig() {}

    /** Runs after consent (e.g. ask for the notification permission). */
    protected open suspend fun onAfterConsent() {}

    /** Return true if the host navigated itself. */
    protected open fun onNavigate(target: Class<out Activity>): Boolean = false

    @Composable
    protected open fun Content(adKey: String?) {
        SplashScreen(adKey)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* splash cannot be skipped */ }
        })
        setContent {
            AdKitMaterialTheme(AdKit.config.theme) { Content(nativeKey.value) }
        }
        run()
    }

    private fun run() {
        if (started) return
        started = true
        val t0 = SystemClock.elapsedRealtime()
        AdKit.prefs.openCount = AdKit.prefs.openCount + 1
        lifecycleScope.launch {
            // Config, consent and the Mobile Ads SDK start in parallel (they used to run one
            // after another and kept users on splash for 10+ seconds).
            // Every step is capped so a slow or broken device (old Play services / WebView,
            // no network) can never keep the user on splash forever.
            val config = async { withTimeoutOrNull(CONFIG_TIMEOUT_MS) { onLoadConfig() } }
            withTimeoutOrNull(CONSENT_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    AdKit.consent.gather(this@AdKitSplashActivity) { if (cont.isActive) cont.resume(Unit) }
                }
            }
            val ads = async {
                withTimeoutOrNull(ADS_INIT_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        AdKit.startMobileAds(this@AdKitSplashActivity) { if (cont.isActive) cont.resume(Unit) }
                    }
                }
            }
            config.await()
            ads.await()
            val newUser = !AdKit.flow.isFirstOpenDone()
            val ao = AdKit.appOpenSettings()
            val interKey = when {
                newUser -> AdKeys.SPLASH_INTER
                ao.enabled && ao.onColdStart -> AdKeys.APP_OPEN_RESUME // returning user: app open instead of splash inter
                else -> AdKeys.SPLASH_INTER_OLD
            }
            AdKit.preloadInter(this@AdKitSplashActivity, interKey)
            nativeKey.value = if (newUser) AdKeys.SPLASH_NATIVE else AdKeys.SPLASH_NATIVE_OLD
            // Warm up the next screen's ads while the user is on splash.
            if (!AdKit.prefs.languageDone) {
                AdKit.preloadNative(this@AdKitSplashActivity, AdKeys.LFO1_NATIVE)
            } else if (!AdKit.prefs.onboardingDone) {
                AdKit.preloadNative(this@AdKitSplashActivity, AdKeys.ONB1_NATIVE)
            }
            withTimeoutOrNull(PERMISSION_TIMEOUT_MS) { onAfterConsent() }
            val left = minSplashMs - (SystemClock.elapsedRealtime() - t0)
            if (left > 0) delay(left)
            var moved = false
            val go = { if (!moved) { moved = true; goNext() } }
            // Safety net: leave splash even if the inter never calls back.
            AdKit.main.postDelayed({ if (!AdKit.isFullScreenShowing()) go() }, INTER_HARD_CAP_MS)
            try {
                AdKit.showInterWaiting(this@AdKitSplashActivity, interKey) { go() }
            } catch (e: Exception) {
                android.util.Log.e("AdKitSplash", "splash inter failed", e)
                go()
            }
        }
    }

    private companion object {
        const val CONFIG_TIMEOUT_MS = 8_000L
        const val CONSENT_TIMEOUT_MS = 15_000L
        const val ADS_INIT_TIMEOUT_MS = 5_000L
        const val PERMISSION_TIMEOUT_MS = 30_000L
        const val INTER_HARD_CAP_MS = 12_000L
    }

    private fun goNext() {
        if (isFinishing) return
        val target = AdKit.flow.nextAfterSplash()
        if (!onNavigate(target)) AdKit.flow.open(this, target)
    }

    @Composable
    protected fun SplashScreen(adKey: String?) {
        val theme = AdKit.config.theme
        val cfg = AdKit.config
        Column(
            Modifier
                .fillMaxSize()
                .background(theme.background.c())
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (cfg.splashIcon != 0) {
                        Image(
                            painterResource(cfg.splashIcon),
                            contentDescription = null,
                            modifier = Modifier.size(112.dp).clip(RoundedCornerShape(24.dp)),
                        )
                    }
                    if (cfg.splashTitle != 0) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(cfg.splashTitle),
                            color = theme.text.c(),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.width(140.dp),
                        color = theme.primary.c(),
                        trackColor = theme.rowBackground.c(),
                    )
                }
            }
            if (adKey != null) {
                NativeAdSlot(adKey, Modifier.padding(12.dp))
            }
        }
    }
}
