package com.thebes.adkit.core

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.thebes.adkit.AdKit

/** Google UMP (GDPR / US state privacy) — must finish before the first ad request. */
class ConsentManager internal constructor() {

    private val tag = "AdKitConsent"

    /** EEA debug geography for QA; set before splash runs. */
    var debugEea: Boolean = false

    fun canRequestAds(context: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(context).canRequestAds()

    /** Whether the app must show a "Privacy options" entry in settings. */
    fun isPrivacyOptionsRequired(context: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity, onDone: () -> Unit = {}) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDone() }
    }

    /** Request consent info and show the form if needed. [onDone] runs exactly once on the main thread. */
    fun gather(activity: Activity, onDone: () -> Unit) {
        if (!AdKit.config.consent) {
            onDone()
            return
        }
        val builder = ConsentRequestParameters.Builder()
        if (debugEea) {
            val debug = ConsentDebugSettings.Builder(activity)
                .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
                .apply { AdKit.config.testDeviceIds.forEach { addTestDeviceHashedId(it) } }
                .build()
            builder.setConsentDebugSettings(debug)
        }
        var finished = false
        val finish = {
            if (!finished) {
                finished = true
                onDone()
            }
        }
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            builder.build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(tag, "consent form: ${error.message}")
                    AdKit.event("adkit_consent", "can_request" to info.canRequestAds())
                    finish()
                }
            },
            { error ->
                Log.w(tag, "consent update failed: ${error.message}")
                finish()
            },
        )
    }
}
