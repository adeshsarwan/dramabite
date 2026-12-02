package com.thebes.adkit.flow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thebes.adkit.AdKit
import com.thebes.adkit.R
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.ui.AdKitMaterialTheme
import com.thebes.adkit.ui.NativeAdSlot
import com.thebes.adkit.ui.c

/**
 * App-open fallback "welcome_native": opened only when its native is already loaded,
 * so it is never empty. Closes itself if the ad is somehow gone.
 */
class AdKitWelcomeBackActivity : ComponentActivity(), AdKitFlowScreen {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = AdKit.config.theme
        setContent {
            AdKitMaterialTheme(theme) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(theme.background.c())
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(24.dp))
                    Text(stringResource(R.string.adkit_welcome_back), color = theme.text.c(), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        NativeAdSlot(AdKeys.WELCOME_NATIVE) { ok -> if (!ok) finish() }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { finish() },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primary.c(), contentColor = theme.onPrimary.c()),
                    ) { Text(stringResource(R.string.adkit_continue), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
            }
        }
    }
}
