package com.thebes.adkit.fullscreen

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.flow.AdKitFlowScreen
import java.lang.ref.WeakReference

/**
 * App open ad when the user comes back to the app (not on cold start — splash covers that).
 * Never over flow screens, excluded screens, or right after another full-screen ad / ad click.
 */
class AppOpenManager internal constructor() : Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {

    private val tag = "AdKitAppOpen"
    private var current: WeakReference<Activity>? = null
    private var suppressNext = false
    private var registered = false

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
        // App went to background: get an ad ready for the way back.
        if (AdKit.flow.isFirstOpenDone()) AdKit.preloadInter(AdKit.app, AdKeys.APP_OPEN_RESUME)
    }

    override fun onStart(owner: LifecycleOwner) {
        val activity = current?.get() ?: return
        if (suppressNext) {
            suppressNext = false
            return
        }
        if (!AdKit.flow.isFirstOpenDone()) return
        if (activity is AdKitFlowScreen) return
        if (AdKit.config.appOpenExcluded.any { it.isInstance(activity) }) return
        if (AdKit.isFullScreenShowing()) return
        Log.d(tag, "resume on ${activity.javaClass.simpleName}")
        AdKit.showInter(activity, AdKeys.APP_OPEN_RESUME) { }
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
