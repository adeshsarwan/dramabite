package com.thebes.adkit.fullscreen

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdFormat
import com.thebes.adkit.core.AdKeys

/**
 * Interstitial / rewarded / app-open cache with a waterfall per placement.
 * All state is touched on the main thread only (GMA callbacks arrive there).
 */
internal class FullScreenAds {

    private class Slot {
        var ad: Any? = null
        var unitId: String = ""
        var loadedAt = 0L
        var loading = false
        var lastShownAt = 0L
        val waiters = mutableListOf<() -> Unit>()
    }

    private val tag = "AdKitFullScreen"
    private val slots = HashMap<String, Slot>()

    @Volatile var showing = false
        private set
    private var lastClosedAt = 0L

    /** Placements shown once per flow: no automatic reload after they close. */
    private val oneShot = setOf(
        AdKeys.SPLASH_INTER, AdKeys.SPLASH_INTER_OLD, AdKeys.INTER_ONBOARD,
    )

    private fun slot(key: String) = slots.getOrPut(key) { Slot() }

    private fun now() = SystemClock.elapsedRealtime()

    private fun expired(s: Slot, format: AdFormat): Boolean {
        val ttl = if (format == AdFormat.APP_OPEN) 4 * 3_600_000L else 3_600_000L
        return now() - s.loadedAt > ttl
    }

    fun isReady(key: String): Boolean {
        val s = slots[key] ?: return false
        val p = AdKit.placement(key) ?: return false
        if (s.ad != null && expired(s, p.format)) s.ad = null
        return s.ad != null
    }

    /** Milliseconds since the last full-screen ad closed (Long.MAX_VALUE if none yet). */
    fun sinceLastClose(): Long = if (lastClosedAt == 0L) Long.MAX_VALUE else now() - lastClosedAt

    fun preload(context: Context, key: String) {
        AdKit.main.post { preloadInternal(context.applicationContext, key) }
    }

    private fun preloadInternal(context: Context, key: String) {
        if (!AdKit.canShow(key)) return
        val p = AdKit.placement(key) ?: return
        val s = slot(key)
        if (s.loading || isReady(key)) return
        s.loading = true
        AdKit.event("adkit_request", "placement" to key, "format" to p.format.name.lowercase())
        loadAt(context, key, p.format, AdKit.ids(key), 0)
    }

    private fun loadAt(context: Context, key: String, format: AdFormat, ids: List<String>, index: Int) {
        val s = slot(key)
        if (index >= ids.size) {
            s.loading = false
            Log.d(tag, "$key: no fill")
            AdKit.event("adkit_no_fill", "placement" to key)
            flushWaiters(s)
            return
        }
        val id = ids[index]
        val request = AdRequest.Builder().build()
        val next = { e: LoadAdError ->
            Log.d(tag, "$key: ${id.takeLast(10)} failed ${e.code} ${e.message}")
            loadAt(context, key, format, ids, index + 1)
        }
        val loaded = { ad: Any ->
            s.ad = ad
            s.unitId = id
            s.loadedAt = now()
            s.loading = false
            Log.d(tag, "$key: loaded ${id.takeLast(10)}")
            AdKit.event("adkit_loaded", "placement" to key)
            flushWaiters(s)
        }
        when (format) {
            AdFormat.INTERSTITIAL -> InterstitialAd.load(context, id, request, object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    ad.setOnPaidEventListener { AdKit.reportPaid(key, format, id, it) }
                    loaded(ad)
                }
                override fun onAdFailedToLoad(e: LoadAdError) = next(e)
            })
            AdFormat.REWARDED -> RewardedAd.load(context, id, request, object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    ad.setOnPaidEventListener { AdKit.reportPaid(key, format, id, it) }
                    loaded(ad)
                }
                override fun onAdFailedToLoad(e: LoadAdError) = next(e)
            })
            AdFormat.APP_OPEN -> AppOpenAd.load(context, id, request, object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    ad.setOnPaidEventListener { AdKit.reportPaid(key, format, id, it) }
                    loaded(ad)
                }
                override fun onAdFailedToLoad(e: LoadAdError) = next(e)
            })
            else -> {
                s.loading = false
                Log.w(tag, "$key: format $format is not full-screen")
                flushWaiters(s)
            }
        }
    }

    private fun flushWaiters(s: Slot) {
        val list = s.waiters.toList()
        s.waiters.clear()
        list.forEach { it() }
    }

    fun show(activity: Activity, key: String, wait: Boolean, onReward: (() -> Unit)?, onDone: (Boolean) -> Unit) {
        AdKit.main.post { showInternal(activity, key, wait, onReward, onDone) }
    }

    private fun showInternal(activity: Activity, key: String, wait: Boolean, onReward: (() -> Unit)?, onDone: (Boolean) -> Unit) {
        var finished = false
        val done = { shown: Boolean ->
            if (!finished) {
                finished = true
                onDone(shown)
            }
        }
        val p = AdKit.placement(key)
        if (p == null || !AdKit.canShow(key) || showing) {
            done(false)
            return
        }
        val userInitiated = p.format == AdFormat.REWARDED
        val s = slot(key)
        if (!userInitiated) {
            if (sinceLastClose() < AdKit.fullScreenCooldownMs) return done(false)
            if (p.intervalSec > 0 && s.lastShownAt > 0 && now() - s.lastShownAt < p.intervalSec * 1000L) return done(false)
            if (p.everyN > 1 && AdKit.prefs.incrementCounter(key) % p.everyN != 0) return done(false)
        }

        if (isReady(key)) {
            present(activity, key, onReward, done)
            return
        }
        preloadInternal(activity.applicationContext, key)
        if (!wait) {
            done(false)
            return
        }
        val timeout = Runnable {
            Log.d(tag, "$key: wait timed out")
            AdKit.event("adkit_timeout", "placement" to key)
            done(false)
        }
        s.waiters += {
            AdKit.main.removeCallbacks(timeout)
            if (!finished) {
                if (isReady(key)) present(activity, key, onReward, done) else done(false)
            }
        }
        AdKit.main.postDelayed(timeout, p.timeoutMs)
    }

    private fun present(activity: Activity, key: String, onReward: (() -> Unit)?, done: (Boolean) -> Unit) {
        val s = slot(key)
        val ad = s.ad
        val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (ad == null || activity.isFinishing || activity.isDestroyed || !foreground) {
            done(false)
            return
        }
        s.ad = null
        showing = true
        var rewarded = false
        val callback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                AdKit.event("adkit_show", "placement" to key)
            }

            override fun onAdClicked() {
                AdKit.event("adkit_click", "placement" to key)
            }

            override fun onAdDismissedFullScreenContent() {
                showing = false
                lastClosedAt = now()
                s.lastShownAt = now()
                if (key !in oneShot) preloadInternal(activity.applicationContext, key)
                if (rewarded) onReward?.invoke()
                done(true)
            }

            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                Log.w(tag, "$key: show failed ${e.message}")
                showing = false
                if (key !in oneShot) preloadInternal(activity.applicationContext, key)
                done(false)
            }
        }
        when (ad) {
            is InterstitialAd -> {
                ad.fullScreenContentCallback = callback
                ad.show(activity)
            }
            is RewardedAd -> {
                ad.fullScreenContentCallback = callback
                ad.show(activity) { rewarded = true }
            }
            is AppOpenAd -> {
                ad.fullScreenContentCallback = callback
                ad.show(activity)
            }
            else -> {
                showing = false
                done(false)
            }
        }
    }
}
