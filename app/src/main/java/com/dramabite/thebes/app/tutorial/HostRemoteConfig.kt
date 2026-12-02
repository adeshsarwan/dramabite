package com.dramabite.thebes.app.tutorial

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdKeys
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.dramabite.thebes.app.ads.ManegeUtilsView
import com.dramabite.thebes.app.applicationPreference.ControlPreference
import com.dramabite.thebes.app.engineBox.client.ApiConfig
import com.dramabite.thebes.app.engineBox.client.EngineClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Host Firebase Remote Config for API URLs + host-page ad unit IDs.
 * Runs from [AppSplashActivity.onLoadConfig] before consent and the first ad request.
 */
object HostRemoteConfig {

    private const val TAG = "HostRemoteConfig"
    private const val ASSET_REMOTE_CONFIG = "remote_config.json"

    suspend fun ensureLoaded(context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            ManegeUtilsView.isUtilsManege(context)
            val versionCode = versionCode(context)
            val key = (ApiConfig.ssfsfsfsf ?: "") + versionCode
            Log.d(TAG, "Loading host RC key=$key versionCode=$versionCode")

            val remoteConfig = FirebaseRemoteConfig.getInstance()
            remoteConfig.setConfigSettingsAsync(
                FirebaseRemoteConfigSettings.Builder()
                    .setMinimumFetchIntervalInSeconds(0)
                    .build()
            )
            // Splash waits on this: cap the network fetch, fall back to the last fetched values.
            try {
                Tasks.await(remoteConfig.fetch(0), 4, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.w(TAG, "RC fetch slow/failed — using last fetched values", e)
            }
            try {
                Tasks.await(remoteConfig.activate(), 2, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.w(TAG, "RC activate failed", e)
            }

            // Base config: Firebase appVersionCode{N} if present, else the bundled asset.
            // (DramaSnack keeps only the buyer's ad parameters in Firebase.)
            val json = remoteConfig.getString(key)
            val base = (json.isNotBlank() && applyFull(context, json)).also {
                if (it) Log.i(TAG, "Host RC applied from Firebase")
                else Log.i(TAG, "No Firebase base config for key=$key — using assets")
            } || applyFromAssets(context)
            applyBuyerParams(remoteConfig)
            return@withContext base
        } catch (e: Exception) {
            Log.e(TAG, "Firebase RC fetch failed — falling back to assets", e)
        }
        applyFromAssets(context)
    }

    /** Media-buyer parameters (only these live in Firebase Remote Config). */
    const val RC_ADS_CONFIG = "ads_config"
    const val RC_EPISODE_UNLOCK = "episode_unlock"

    /**
     * Overlay the media buyer's Remote Config parameters on top of the base config.
     * Invalid JSON is ignored (the bundled values stay).
     */
    private fun applyBuyerParams(remoteConfig: FirebaseRemoteConfig) {
        remoteConfig.getString(RC_ADS_CONFIG).takeIf { it.isNotBlank() }?.let {
            try {
                applyAdKit(JSONObject(it))
                Log.i(TAG, "ads_config applied from Firebase")
            } catch (e: Exception) {
                Log.e(TAG, "ads_config invalid — ignored", e)
            }
        }
        remoteConfig.getString(RC_EPISODE_UNLOCK).takeIf { it.isNotBlank() }?.let {
            try {
                applyEpisodeUnlock(JSONObject(it))
                Log.i(TAG, "episode_unlock applied from Firebase")
            } catch (e: Exception) {
                Log.e(TAG, "episode_unlock invalid — ignored", e)
            }
        }
    }

    /**
     * AdKit section: placements, screens, app open. Post-login managers still read
     * ControlPreference lists, so feed them from the same placements (disabled = empty).
     */
    private fun applyAdKit(adkit: JSONObject) {
        AdKit.applyRemoteConfig(adkit)
        fun ids(key: String): ArrayList<String> =
            if (AdKit.placement(key)?.enabled == false || !AdKit.adsEnabled) ArrayList()
            else ArrayList(AdKit.ids(key))
        ControlPreference.set_InterList_Ids_List(ids(AdKeys.INTER_GENERAL))
        ControlPreference.set_RewardList_Ids_List(ids(AdKeys.REWARDED_UNLOCK))
        ControlPreference.set_NativeList_Ids_List(ids(AdKeys.HOME_NATIVE))
        ControlPreference.set_BannerList_Ids_List(ids(AdKeys.BANNER))
        // Legacy app open = push-notification open only (AdKit handles resume).
        val ao = AdKit.appOpenSettings()
        ControlPreference.set_AppOpenList_Ids_List(
            if (ao.enabled && ao.onNotification) ids(AdKeys.APP_OPEN_RESUME) else ArrayList()
        )
        ControlPreference.set_HomeNativeCol_Ids_List(ids(AdKeys.HOME_NATIVE_SMALL))
        // Per-placement / per-screen switches replace the old global after-login gate.
        ControlPreference.setAfterLoginAdsShow(AdKit.adsEnabled)
    }

    /** { free_episodes, watch_ad_to_unlock, max_ad_unlocks_per_day, coins_per_episode } */
    private fun applyEpisodeUnlock(eu: JSONObject) {
        if (eu.has("free_episodes")) ControlPreference.setUserFreeEpisodes(eu.optInt("free_episodes"))
        ControlPreference.setWatchAdUnlockEnabled(eu.optBoolean("watch_ad_to_unlock", true))
        if (eu.has("max_ad_unlocks_per_day")) ControlPreference.setWatchAdFreeVideo(eu.optInt("max_ad_unlocks_per_day"))
        if (eu.has("coins_per_episode")) ControlPreference.setEpisodeCoinCost(eu.optLong("coins_per_episode"))
    }

    /** Dev / first-boot fallback when Firebase parameter [appVersionCode{N}] is missing. */
    private fun applyFromAssets(context: Context): Boolean {
        return try {
            val json = context.assets.open(ASSET_REMOTE_CONFIG).bufferedReader().use { it.readText() }
            val ok = applyFull(context, json)
            if (ok) {
                Log.i(TAG, "Host RC applied from assets/$ASSET_REMOTE_CONFIG")
            } else {
                Log.e(TAG, "Assets RC parse failed for $ASSET_REMOTE_CONFIG")
            }
            ok
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read assets/$ASSET_REMOTE_CONFIG", e)
            false
        }
    }

    /**
     * Full host RC: engine_box + publisher ad units into [ControlPreference].
     * Ad units follow Remote Config `test_id` only (false = live AdMob units).
     */
    fun applyFull(context: Context, jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)
            FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(true)

            val useTestAds = root.optBoolean("test_id", false)
            ControlPreference.setTestIdAds(useTestAds)

            val publisher = if (useTestAds) {
                root.optJSONObject(ControlPreference.PUBLISHER_AD_UNITS_MANGE_TEST)
                    ?: root.getJSONObject(ControlPreference.PUBLISHER_AD_UNITS_MANGE)
            } else {
                root.getJSONObject(ControlPreference.PUBLISHER_AD_UNITS_MANGE)
            }
            Log.d(
                TAG,
                "ads mode test_id=$useTestAds " +
                    "key=${if (useTestAds) ControlPreference.PUBLISHER_AD_UNITS_MANGE_TEST else ControlPreference.PUBLISHER_AD_UNITS_MANGE}"
            )

            ControlPreference.set_Home_New_Ads_Position(
                publisher.getInt(ControlPreference.HOME_NEW_NATIVE_ADS_POSITION)
            )
            ControlPreference.set_Home_Ranking_Ads_Position(
                publisher.getInt(ControlPreference.HOME_RANKING_NATIVE_ADS_POSITION)
            )
            ControlPreference.set_Splash_ads_show_type(
                publisher.getString("splash_ads_show_type")
            )

            ControlPreference.set_SplashNative_Ids_List(
                stringList(publisher, ControlPreference.SPLASH_NATIVE_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_SplashNativeOld_Ids_List(
                stringList(publisher, ControlPreference.SPLASH_NATIVE_OLD_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_SplashInter_Ids_List(
                stringList(publisher, ControlPreference.SPLASH_INTER_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_SplashInterOld_Ids_List(
                stringList(publisher, ControlPreference.SPLASH_INTER_OLD_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_LanguageNative_Ids_List(
                stringList(publisher, ControlPreference.LANGUAGE_NATIVE_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_LanguageNativeSuccess_Ids_List(
                stringList(publisher, ControlPreference.LANGUAGE_NATIVE_SUCCESS_ADS_ID_LIST)
            )
            ControlPreference.set_LanguageNativeOld_Ids_List(
                stringList(publisher, ControlPreference.LANGUAGE_NATIVE_OLD_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_LanguageNativeLfo2Two_Ids_List(
                stringList(publisher, ControlPreference.LANGUAGE_NATIVE_LFO2_TWO_ADS_ID_LIST)
            )
            ControlPreference.set_LanguageNativeLfo2Three_Ids_List(
                stringList(publisher, ControlPreference.LANGUAGE_NATIVE_LFO2_THREE_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard1Native_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD1_NATIVE_OLD_ADS_ID_LIST, required = true)
            )
            ControlPreference.set_OnBoard1TwoNative_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD1_NATIVE_TWO_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard2Native_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD2_NATIVE_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard2TwoNative_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD2_NATIVE_TWO_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard3Native_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD3_NATIVE_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard3TwoNative_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD3_NATIVE_TWO_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard3ThreeNative_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD3_NATIVE_THREE_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard4Native_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD4_NATIVE_ADS_ID_LIST)
            )
            ControlPreference.set_OnBoard4TwoNative_Ids_List(
                stringList(publisher, ControlPreference.ONBOARD4_NATIVE_TWO_ADS_ID_LIST)
            )
            ControlPreference.set_InterOnboard_Ids_List(
                stringList(publisher, ControlPreference.INTER_ONBOARD_ADS_ID_LIST)
            )
            ControlPreference.set_AppOpenList_Ids_List(
                stringList(publisher, ControlPreference.PUBLISHER_APP_OPEN_AD_ID, required = true)
            )
            ControlPreference.set_NativeList_Ids_List(
                stringList(publisher, ControlPreference.PUBLISHER_NATIVE_AD_ID, required = true)
            )
            ControlPreference.set_HomeNativeCol_Ids_List(
                stringList(publisher, ControlPreference.HOME_NATIVE_COL_ADS_ID_LIST)
            )
            ControlPreference.set_InterList_Ids_List(
                stringList(publisher, ControlPreference.PUBLISHER_INTERSTITIAL_AD_ID, required = true)
            )
            ControlPreference.set_BannerList_Ids_List(
                stringList(publisher, ControlPreference.PUBLISHER_BANNER_AD_ID, required = true)
            )
            ControlPreference.set_RewardList_Ids_List(
                stringList(publisher, ControlPreference.PUBLISHER_REWARD_AD_ID, required = true)
            )

            ControlPreference.setWatchAdFreeVideo(root.getInt("int_watch_ad_free_video"))
            ControlPreference.setUserFreeEpisodes(root.getInt("int_user_free_episode"))
            ControlPreference.setPrivacyPolicy(root.getString("url_privacy_policy"))
            ControlPreference.setHelpFeedback(root.getString("url_help_feedback"))
            ControlPreference.setInterstitialAdThreshold(root.getInt("interstitial_ad_count"))
            ControlPreference.setInterstitialShow(root.getBoolean("interstitial_ad_show"))
            ControlPreference.setAfterLoginAdsShow(root.optBoolean("after_login_ads_show", false))
            ControlPreference.setVastExoPlayerUrl(root.getString("exo_player_vast_url"))
            ControlPreference.setInterBottomAdsCount(root.getInt("inter_bottom_ads_count"))
            ControlPreference.setExoplayerImaShow(root.getBoolean("exo_player_ima_show"))
            ControlPreference.setExoplayerImaAfterReelsShowCount(root.getInt("exo_player_ima_ads_count"))

            root.optJSONObject("adkit")?.let { applyAdKit(it) }
            root.optJSONObject("episode_unlock")?.let { applyEpisodeUnlock(it) }

            val engine = root.getJSONObject("engine_box")
            ControlPreference.setMainBaseUrl(engine.getString("main_base_url"))
            ControlPreference.setMainAk(engine.getString("main_ak"))
            ControlPreference.setMainSk(engine.getString("main_sk"))
            ControlPreference.setTransactionUrl(engine.getString("main_transaction_url"))
            ControlPreference.setCountryUrl(engine.getString("main_country_url"))
            ControlPreference.setInrPlans(root.getJSONObject("inr_premium_plan_details").toString())
            ControlPreference.setUsdPlans(root.getJSONObject("usd_premium_plan_details").toString())

            EngineClient.resetClient()
            Log.i(
                TAG,
                "Applied host ads: langOld=${ControlPreference.get_LanguageNativeOld_Ids_List().size} " +
                    "ob1=${ControlPreference.get_OnBoard1Native_Ids_List().size} " +
                    "native=${ControlPreference.get_NativeList_Ids_List().size} " +
                    "baseUrl=${ControlPreference.getMainBaseUrl()}"
            )
            ControlPreference.getMainBaseUrl().isNotBlank()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse host RC JSON", e)
            false
        }
    }

    private fun stringList(
        publisher: JSONObject,
        key: String,
        required: Boolean = false,
    ): ArrayList<String> {
        val out = ArrayList<String>()
        try {
            val arr: JSONArray = publisher.getJSONArray(key)
            for (i in 0 until arr.length()) {
                out.add(arr.getString(i))
            }
        } catch (e: Exception) {
            if (required) throw e
            Log.w(TAG, "Optional ad key missing: $key")
        }
        return out
    }

    private fun versionCode(context: Context): Int {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        } catch (_: PackageManager.NameNotFoundException) {
            1
        }
    }

}
