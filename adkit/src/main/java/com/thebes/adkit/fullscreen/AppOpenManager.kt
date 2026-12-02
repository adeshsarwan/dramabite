package com.thebes.adkit.fullscreen

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.flow.AdKitFlowScreen
import com.thebes.adkit.flow.AdKitWelcomeBackActivity
import java.lang.ref.WeakReference

/**
 * App open when the user comes back to the app, driven by Remote Config "adkit.app_open".
 *
 * No blank screen on no fill: an ad is shown only if one is already loaded (it is loaded when
 * the app goes to the background). Otherwise the fallback runs ("inter" / "welcome_native",
 * also only if already loaded) or the user simply returns to the screen they left.
 */
class AppOpenManager internal constructor() : Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {

    private val tag = "AdKitAppOpen"
    private var current: WeakReference<Activity>? = null
    private var suppressNext = false
    private var registered = false
    private var backgroundAt = 0L
    private var lastShownAt = 0L
    private var shownThisSession = 0

    internal fun register(app: Application) {
        if (registered) return
        registered = true
        app.registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    /** Skip the next resume (call before opening billing, sign-in, share sheets, external links). */
    fun suppressOnce() {
        suppressNext = true
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundAt = SystemClock.elapsedRealtime()
        val s = AdKit.appOpenSettings()
        if (!AdKit.flow.isFirstOpenDone() || !s.enabled || !s.onResume) return
        // Get an ad ready for the way back.
        AdKit.preloadInter(AdKit.app, AdKeys.APP_OPEN_RESUME)
        when (s.fallback) {
            "inter" -> AdKit.preloadInter(AdKit.app, AdKeys.INTER_GENERAL)
            "welcome_native" -> AdKit.preloadNative(AdKit.app, AdKeys.WELCOME_NATIVE)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        val activity = current?.get() ?: return
        val now = SystemClock.elapsedRealtime()
        val awayMs = if (backgroundAt == 0L) 0L else now - backgroundAt
        if (suppressNext) {
            suppressNext = false
            return
        }
        val s = AdKit.appOpenSettings()
        if (!s.enabled || !s.onResume) return
        if (backgroundAt == 0L) return // cold start: splash handles it
        if (!AdKit.flow.isFirstOpenDone()) return
        if (activity is AdKitFlowScreen) return
        if (AdKit.config.appOpenExcluded.any { it.isInstance(activity) }) return
        val screen = AdKit.screenOf(activity)
        if (screen != null && (screen in s.excludedScreens || !AdKit.isScreenEnabled(screen))) return
        if (awayMs < s.minBackgroundSec * 1000L) return
        if (lastShownAt > 0 && now - lastShownAt < s.intervalSec * 1000L) return
        if (s.maxPerSession in 1..shownThisSession) return
        if (AdKit.isFullScreenShowing()) return

        val onShown = { shown: Boolean ->
            if (shown) {
                lastShownAt = SystemClock.elapsedRealtime()
                shownThisSession++
            }
        }
        if (AdKit.isReady(AdKeys.APP_OPEN_RESUME)) {
            Log.d(tag, "app open on ${activity.javaClass.simpleName}")
            AdKit.showInter(activity, AdKeys.APP_OPEN_RESUME, onShown)
            return
        }
        // No app open loaded → fallback, and only if that ad is ready too. Never a blank screen.
        when (s.fallback) {
            "inter" -> if (AdKit.isReady(AdKeys.INTER_GENERAL)) {
                Log.d(tag, "fallback inter")
                AdKit.showInter(activity, AdKeys.INTER_GENERAL, onShown)
            }
            "welcome_native" -> if (AdKit.natives.hasReady(AdKeys.WELCOME_NATIVE) && AdKit.canShow(AdKeys.WELCOME_NATIVE)) {
                Log.d(tag, "fallback welcome native")
                activity.startActivity(Intent(activity, AdKitWelcomeBackActivity::class.java))
                onShown(true)
            }
        }
        AdKit.event("adkit_app_open_no_fill", "fallback" to s.fallback)
    }

    override fun onActivityStarted(activity: Activity) {
        if (!AdKit.isFullScreenShowing()) current = WeakReference(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        if (!AdKit.isFullScreenShowing()) current = WeakReference(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {
        if (current?.get() === activity) current = null
    }
}
