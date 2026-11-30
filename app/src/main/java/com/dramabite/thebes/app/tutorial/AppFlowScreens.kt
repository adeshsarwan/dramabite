package com.dramabite.thebes.app.tutorial

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.dramabite.thebes.app.applicationPreference.ControlPreference
import com.thebes.adkit.flow.AdKitLanguageActivity
import com.thebes.adkit.flow.AdKitOnboardingActivity
import com.thebes.adkit.flow.AdKitSplashActivity
import kotlinx.coroutines.CompletableDeferred

/** Splash: host Remote Config (API + ad placements) → consent (AdKit) → notification permission. */
class AppSplashActivity : AdKitSplashActivity() {

    private val permissionResult = CompletableDeferred<Boolean>()
    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionResult.complete(granted)
        }

    override suspend fun onLoadConfig() {
        val ok = HostRemoteConfig.ensureLoaded(applicationContext)
        Log.i(TAG, "HostRemoteConfig loaded=$ok baseUrl=${ControlPreference.getMainBaseUrl()}")
    }

    override suspend fun onAfterConsent() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) return
        requestPermission.launch(permission)
        Log.i(TAG, "POST_NOTIFICATIONS granted=${permissionResult.await()}")
    }

    private companion object {
        const val TAG = "AppSplash"
    }
}

/** Language: apply the chosen locale to the host app. */
class AppLanguageActivity : AdKitLanguageActivity() {
    override fun onLanguageSelected(code: String) {
        val shortCode = code.substringBefore('-').ifBlank { "en" }
        ControlPreference.setAppLanguage(shortCode)
        ControlPreference.setLanguage(shortCode)
        ControlPreference.setLanguageScreen(true)
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(shortCode))
    }
}

/** Onboarding: mark host first-open prefs (login is optional, from Home/Profile). */
class AppOnboardingActivity : AdKitOnboardingActivity() {
    override fun onOnboardingFinished() {
        ControlPreference.setSdkOnboardingScreen(true)
        ControlPreference.setLoginScreen(true)
    }
}
