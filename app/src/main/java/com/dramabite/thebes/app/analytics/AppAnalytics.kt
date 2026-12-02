package com.dramabite.thebes.app.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Every app → Firebase Analytics signal in one place, so the media buyer can optimise
 * Google Ads (App campaigns / tROAS) on Firebase events instead of an MMP.
 *
 * Automatic (Firebase SDK): first_open (install), session_start, user_engagement,
 * screen_view for activities, app_update, app_remove.
 * Ad revenue: ad_impression with value + currency on every paid impression
 * (AdKit onPaid + legacy managers).
 *
 * Conversions to mark in Firebase → Google Ads: first_open, purchase, ad_impression,
 * episode_milestone_5, unlock_episode, login, tutorial_complete.
 */
object AppAnalytics {

    private const val TAG = "AppAnalytics"
    private const val PREFS = "app_analytics"
    private lateinit var fa: FirebaseAnalytics
    private lateinit var appContext: Context
    private val playedThisSession = HashSet<String>()

    /** Episodes-watched milestones worth optimising on (fired once per user). */
    private val MILESTONES = intArrayOf(1, 3, 5, 10, 20, 50)

    @JvmStatic
    fun init(context: Context) {
        appContext = context.applicationContext
        fa = FirebaseAnalytics.getInstance(appContext)
    }

    private fun log(name: String, params: Bundle? = null) {
        if (!::fa.isInitialized) return
        fa.logEvent(name, params)
        Log.d(TAG, "$name ${params ?: ""}")
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- screens

    /** Fragments / tabs (activities are logged automatically). */
    @JvmStatic
    fun screen(name: String) {
        log(FirebaseAnalytics.Event.SCREEN_VIEW, Bundle().apply {
            putString(FirebaseAnalytics.Param.SCREEN_NAME, name)
            putString(FirebaseAnalytics.Param.SCREEN_CLASS, name)
        })
    }

    // ---------------------------------------------------------------- first-open funnel

    @JvmStatic
    fun languageSelected(code: String) {
        log("select_language", Bundle().apply { putString("language", code) })
        fa.setUserProperty("app_language", code)
    }

    @JvmStatic
    fun tutorialBegin() = log(FirebaseAnalytics.Event.TUTORIAL_BEGIN)

    @JvmStatic
    fun tutorialComplete() = log(FirebaseAnalytics.Event.TUTORIAL_COMPLETE)

    // ---------------------------------------------------------------- account

    /** [method] = "phone" | "google". */
    @JvmStatic
    fun login(uid: String?, method: String, isNewUser: Boolean) {
        if (!uid.isNullOrBlank()) fa.setUserId(uid)
        log(if (isNewUser) FirebaseAnalytics.Event.SIGN_UP else FirebaseAnalytics.Event.LOGIN,
            Bundle().apply { putString(FirebaseAnalytics.Param.METHOD, method) })
    }

    // ---------------------------------------------------------------- content

    @JvmStatic
    fun seriesOpen(seriesId: String?, title: String?) {
        log(FirebaseAnalytics.Event.SELECT_CONTENT, Bundle().apply {
            putString(FirebaseAnalytics.Param.CONTENT_TYPE, "series")
            putString(FirebaseAnalytics.Param.ITEM_ID, seriesId ?: "unknown")
            title?.let { putString(FirebaseAnalytics.Param.ITEM_NAME, it.take(100)) }
        })
    }

    /** First play of an episode in this session; drives the episodes-watched milestones. */
    @JvmStatic
    fun episodePlay(seriesId: String?, episodeIndex: Int) {
        val key = "${seriesId}_$episodeIndex"
        if (!playedThisSession.add(key)) return
        log("episode_play", Bundle().apply {
            putString("series_id", seriesId ?: "unknown")
            putLong("episode", (episodeIndex + 1).toLong())
        })
        val total = prefs().getInt("episodes_played", 0) + 1
        prefs().edit().putInt("episodes_played", total).apply()
        if (total in MILESTONES) {
            log("episode_milestone_$total")
            fa.setUserProperty("episodes_bucket", bucket(total))
        }
    }

    private fun bucket(n: Int) = when {
        n >= 50 -> "50+"
        n >= 20 -> "20-49"
        n >= 10 -> "10-19"
        n >= 5 -> "5-9"
        else -> "1-4"
    }

    /** [method] = "coins" | "ad" | "vip". */
    @JvmStatic
    fun unlockEpisode(seriesId: String?, episodeIndex: Int, method: String, coins: Long) {
        log("unlock_episode", Bundle().apply {
            putString("series_id", seriesId ?: "unknown")
            putLong("episode", (episodeIndex + 1).toLong())
            putString(FirebaseAnalytics.Param.METHOD, method)
            if (coins > 0) putLong("coins", coins)
        })
        if (method == "coins" && coins > 0) {
            log(FirebaseAnalytics.Event.SPEND_VIRTUAL_CURRENCY, Bundle().apply {
                putString(FirebaseAnalytics.Param.VIRTUAL_CURRENCY_NAME, "coins")
                putLong(FirebaseAnalytics.Param.VALUE, coins)
                putString(FirebaseAnalytics.Param.ITEM_NAME, "episode")
            })
        }
    }

    /** Same as [unlockEpisode] from an unlock key "<seriesId>_ep_<index>". */
    @JvmStatic
    fun unlockEpisodeByKey(unlockKey: String?, method: String, coins: Long) {
        val series = unlockKey?.substringBeforeLast("_ep_", "")?.ifBlank { null }
        val ep = unlockKey?.substringAfterLast("_ep_", "")?.toIntOrNull() ?: -1
        unlockEpisode(series, ep, method, coins)
    }

    @JvmStatic
    fun paywallView(source: String) = log("paywall_view", Bundle().apply { putString("source", source) })

    // ---------------------------------------------------------------- purchases

    @JvmStatic
    fun beginCheckout(productId: String, value: Double, currency: String?) {
        log(FirebaseAnalytics.Event.BEGIN_CHECKOUT, Bundle().apply {
            putString(FirebaseAnalytics.Param.ITEM_ID, productId)
            putDouble(FirebaseAnalytics.Param.VALUE, value)
            currency?.let { putString(FirebaseAnalytics.Param.CURRENCY, it) }
        })
    }

    /**
     * Paid Play purchase (coins pack or VIP pass), once per order. value/currency from Play.
     * Main Google Ads purchase conversion (tROAS together with ad_impression).
     */
    @JvmStatic
    fun purchase(productId: String, orderId: String?, value: Double, currency: String?) {
        val category = if (productId.startsWith("membership")) "vip_pass" else "coins"
        log(FirebaseAnalytics.Event.PURCHASE, Bundle().apply {
            putString(FirebaseAnalytics.Param.TRANSACTION_ID, orderId ?: productId)
            putDouble(FirebaseAnalytics.Param.VALUE, value)
            putString(FirebaseAnalytics.Param.CURRENCY, currency ?: "INR")
            putString(FirebaseAnalytics.Param.ITEM_ID, productId)
            putString(FirebaseAnalytics.Param.ITEM_CATEGORY, category)
        })
        if (category == "vip_pass") fa.setUserProperty("is_vip", "true")
        fa.setUserProperty("payer", "true")
    }
}
