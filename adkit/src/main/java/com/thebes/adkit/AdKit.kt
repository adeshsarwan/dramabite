package com.thebes.adkit

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import com.google.android.gms.ads.AdValue
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.thebes.adkit.core.AdFormat
import com.thebes.adkit.core.AdKitConfig
import com.thebes.adkit.core.AdKitPrefs
import com.thebes.adkit.core.ConsentManager
import com.thebes.adkit.core.Placement
import com.thebes.adkit.core.TestAdUnits
import com.thebes.adkit.flow.FirstOpenFlow
import com.thebes.adkit.fullscreen.AppOpenManager
import com.thebes.adkit.fullscreen.FullScreenAds
import com.thebes.adkit.nativead.NativeAds
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In-house ads SDK. One place for every ad in the app:
 *
 * - placements (ad unit waterfalls, on/off, caps) come from Remote Config → [applyRemoteConfig]
 * - first-open flow: splash → language → onboarding → home ([FirstOpenFlow])
 * - formats: native, interstitial, rewarded, app open (on resume)
 *
 * Host wiring: call [init] in Application.onCreate, pass the "adkit" JSON to
 * [applyRemoteConfig] after Remote Config loads, and set [isPremium] / [onPaid] / [onEvent].
 */
object AdKit {

    private const val TAG = "AdKit"

    internal lateinit var app: Application
        private set
    internal var config = AdKitConfig()
        private set
    internal val main = Handler(Looper.getMainLooper())

    private val placements = ConcurrentHashMap<String, Placement>()
    private val screens = ConcurrentHashMap<String, Boolean>()
    private val mobileAdsStarted = AtomicBoolean(false)

    /** Remote master switch ("adkit.enabled"). */
    @Volatile var adsEnabled: Boolean = true
        private set

    /** Remote test switch ("adkit.test_mode"): every placement uses Google's sample units. */
    @Volatile var testMode: Boolean = false
        private set

    @Volatile internal var fullScreenCooldownMs: Long = 20_000

    /** Host: is the user premium (ad-free)? Only applies after the first-open flow. */
    @JvmStatic var isPremium: () -> Boolean = { false }

    /** Host: revenue callback for every paid impression (log to Firebase / attribution here). */
    @JvmStatic var onPaid: (PaidImpression) -> Unit = {}

    /** Host: analytics callback (e.g. FirebaseAnalytics.logEvent). */
    @JvmStatic var onEvent: (name: String, params: Map<String, Any?>) -> Unit = { _, _ -> }

    lateinit var prefs: AdKitPrefs
        private set
    val consent = ConsentManager()
    val flow = FirstOpenFlow()
    internal val natives = NativeAds()
    internal val fullScreen = FullScreenAds()
    val appOpen = AppOpenManager()

    @JvmStatic
    fun init(application: Application, block: AdKitConfig.() -> Unit) {
        app = application
        config = AdKitConfig().apply(block)
        prefs = AdKitPrefs(application)
        fullScreenCooldownMs = config.fullScreenCooldownSec * 1000L
        placements.clear()
        placements.putAll(config.defaultPlacements)
        appOpen.register(application)
        Log.i(TAG, "init placements=${placements.keys}")
    }

    /**
     * Apply the "adkit" section of Remote Config:
     * ```
     * { "enabled": true, "test_mode": false, "cooldown_sec": 20,
     *   "placements": { "splash_inter": { "format": "inter", "ids": ["…"] }, … } }
     * ```
     * Unknown keys are added; keys missing from RC keep their defaults.
     */
    @JvmStatic
    fun applyRemoteConfig(json: JSONObject?) {
        if (json == null) return
        adsEnabled = json.optBoolean("enabled", true)
        testMode = json.optBoolean("test_mode", testMode)
        if (json.has("cooldown_sec")) fullScreenCooldownMs = json.optLong("cooldown_sec") * 1000L
        val list = json.optJSONObject("placements")
        if (list != null) {
            val keys = list.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val o = list.optJSONObject(key) ?: continue
                Placement.fromJson(key, o, placements[key] ?: config.defaultPlacements[key])?.let { placements[key] = it }
            }
        }
        json.optJSONObject("screens")?.let { sc ->
            screens.clear()
            val keys = sc.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                screens[k] = sc.optBoolean(k, true)
            }
        }
        json.optJSONObject("app_open")?.let { config.appOpen.apply(it) }
        Log.i(TAG, "remote config applied enabled=$adsEnabled test=$testMode placements=${placements.size}")
    }

    @JvmStatic
    fun applyRemoteConfig(json: String?) {
        if (json.isNullOrBlank()) return
        try {
            applyRemoteConfig(JSONObject(json))
        } catch (e: Exception) {
            Log.e(TAG, "bad adkit json", e)
        }
    }

    fun placement(key: String): Placement? = placements[key]

    /** Is this screen allowed to show ads? ("adkit.screens.<name>", default true). */
    @JvmStatic
    fun isScreenEnabled(name: String?): Boolean = name == null || screens[name] != false

    /** Screen name registered for this activity (AdKitConfig.screen), or null. */
    @JvmStatic
    fun screenOf(activity: Activity): String? =
        config.screenActivities.entries.firstOrNull { it.key.isInstance(activity) }?.value

    /** App open settings (Remote Config "adkit.app_open"). */
    @JvmStatic
    fun appOpenSettings() = config.appOpen

    fun allPlacements(): Map<String, Placement> = HashMap(placements)

    /** Ad unit IDs for a placement, after test-mode substitution. Empty = do not request. */
    @JvmStatic
    fun ids(key: String): List<String> {
        val p = placements[key] ?: return emptyList()
        if (testMode) return listOf(TestAdUnits.forFormat(p.format, config.adManager))
        return p.ids
    }

    /** Can this placement be requested right now? */
    @JvmStatic
    fun canShow(key: String): Boolean {
        if (!adsEnabled) return false
        val p = placements[key] ?: return false
        if (!p.enabled) return false
        if (!isScreenEnabled(p.screen)) return false
        if (ids(key).isEmpty()) return false
        if (flow.isFirstOpenDone() && isPremium()) return false
        if (config.consent && !consent.canRequestAds(app)) return false
        return true
    }

    /** Starts the Mobile Ads SDK once (after consent). Safe to call repeatedly. */
    @JvmStatic
    fun startMobileAds(context: Context, onReady: () -> Unit = {}) {
        if (!mobileAdsStarted.compareAndSet(false, true)) {
            onReady()
            return
        }
        if (config.testDeviceIds.isNotEmpty()) {
            MobileAds.setRequestConfiguration(
                RequestConfiguration.Builder().setTestDeviceIds(config.testDeviceIds).build()
            )
        }
        Thread {
            MobileAds.initialize(context.applicationContext) {
                Log.i(TAG, "MobileAds ready")
                main.post(onReady)
            }
        }.start()
    }

    // ---------------------------------------------------------------- native

    /** Start loading a native so it is ready when the screen shows it. */
    @JvmStatic
    fun preloadNative(context: Context, key: String) = natives.preload(context, key)

    /**
     * Show a native ad for [key] inside [container] (cleared first). The container is hidden
     * when there is no ad. [onResult] gets true when an ad was rendered.
     */
    @JvmStatic
    @JvmOverloads
    fun showNative(activity: Activity, key: String, container: ViewGroup, onResult: (Boolean) -> Unit = {}) =
        natives.show(activity, key, container, onResult)

    // ---------------------------------------------------------------- full screen

    @JvmStatic
    fun preloadInter(context: Context, key: String) = fullScreen.preload(context, key)

    @JvmStatic
    fun isReady(key: String): Boolean = fullScreen.isReady(key)

    /**
     * Show an interstitial if one is ready and the caps allow it; never waits.
     * [onDone] always runs (true = an ad was shown and closed).
     */
    @JvmStatic
    fun showInter(activity: Activity, key: String, onDone: (Boolean) -> Unit) =
        fullScreen.show(activity, key, wait = false, onReward = null, onDone = onDone)

    /** Like [showInter] but waits up to the placement's timeout for the ad to load (splash, onboarding). */
    @JvmStatic
    fun showInterWaiting(activity: Activity, key: String, onDone: (Boolean) -> Unit) =
        fullScreen.show(activity, key, wait = true, onReward = null, onDone = onDone)

    /** Rewarded ad, user initiated: waits for load, ignores the full-screen cooldown. */
    @JvmStatic
    fun showRewarded(activity: Activity, key: String, onReward: () -> Unit, onDone: (Boolean) -> Unit) =
        fullScreen.show(activity, key, wait = true, onReward = onReward, onDone = onDone)

    /** True while any AdKit full-screen ad is on screen. */
    @JvmStatic
    fun isFullScreenShowing(): Boolean = fullScreen.showing

    // ---------------------------------------------------------------- internal

    /** Ad Manager units ("/123/unit") get an AdManagerAdRequest, AdMob units a plain AdRequest. */
    internal fun request(unitId: String): com.google.android.gms.ads.AdRequest =
        if (unitId.startsWith("/")) com.google.android.gms.ads.admanager.AdManagerAdRequest.Builder().build()
        else com.google.android.gms.ads.AdRequest.Builder().build()

    internal fun reportPaid(key: String, format: AdFormat, unitId: String, value: AdValue) {
        val info = PaidImpression(key, format.name.lowercase(), unitId, value.valueMicros, value.currencyCode, value.precisionType)
        try { onPaid(info) } catch (e: Exception) { Log.e(TAG, "onPaid failed", e) }
    }

    internal fun event(name: String, vararg params: Pair<String, Any?>) {
        try { onEvent(name, params.toMap()) } catch (e: Exception) { Log.e(TAG, "onEvent failed", e) }
    }
}

/** One paid impression. valueMicros / 1e6 = revenue in [currency]. */
data class PaidImpression(
    val placement: String,
    val format: String,
    val adUnitId: String,
    val valueMicros: Long,
    val currency: String,
    val precision: Int,
) {
    val value: Double get() = valueMicros / 1_000_000.0
}
