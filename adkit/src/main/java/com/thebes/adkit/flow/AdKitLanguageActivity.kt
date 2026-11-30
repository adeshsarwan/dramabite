package com.thebes.adkit.flow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thebes.adkit.AdKit
import com.thebes.adkit.R
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.core.LanguageOption
import com.thebes.adkit.ui.AdKitMaterialTheme
import com.thebes.adkit.ui.NativeAdSlot
import com.thebes.adkit.ui.c

/**
 * Language picker. Native LFO1 shows until the user picks a language, then swaps to LFO2.
 * Host overrides [onLanguageSelected] to apply the locale.
 */
open class AdKitLanguageActivity : ComponentActivity(), AdKitFlowScreen {

    private val selected = mutableStateOf<String?>(null)

    /** Apply the chosen language in the host app (prefs, AppCompatDelegate locales…). */
    protected open fun onLanguageSelected(code: String) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected.value = savedInstanceState?.getString("selected")
        AdKit.preloadNative(this, AdKeys.LFO2_NATIVE)
        setContent {
            AdKitMaterialTheme(AdKit.config.theme) { Screen() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selected", selected.value)
    }

    private fun confirm() {
        val code = selected.value ?: return
        onLanguageSelected(code)
        AdKit.flow.markLanguageDone(code)
        AdKit.preloadNative(this, AdKeys.ONB1_NATIVE)
        AdKit.preloadNative(this, AdKeys.ONB_FULL_NATIVE)
        AdKit.flow.open(this, AdKit.flow.nextAfterSplash())
    }

    @Composable
    private fun Screen() {
        val theme = AdKit.config.theme
        val sel = selected.value
        Column(
            Modifier
                .fillMaxSize()
                .background(theme.background.c())
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.adkit_language_title), color = theme.text.c(), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adkit_language_hint), color = theme.textSecondary.c(), fontSize = 13.sp)
                }
                Button(
                    onClick = { confirm() },
                    enabled = sel != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.primary.c(),
                        contentColor = theme.onPrimary.c(),
                        disabledContainerColor = theme.rowBackground.c(),
                        disabledContentColor = theme.textSecondary.c(),
                    ),
                ) { Text(stringResource(R.string.adkit_done), fontWeight = FontWeight.Bold) }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(AdKit.config.languages, key = { it.code }) { lang ->
                    LanguageRow(lang, lang.code == sel) { selected.value = lang.code }
                }
            }
            // LFO1 before a choice, LFO2 after (new request = fresh impression).
            NativeAdSlot(if (sel == null) AdKeys.LFO1_NATIVE else AdKeys.LFO2_NATIVE, Modifier.padding(12.dp))
        }
    }

    @Composable
    private fun LanguageRow(lang: LanguageOption, isSelected: Boolean, onClick: () -> Unit) {
        val theme = AdKit.config.theme
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background((if (isSelected) theme.rowSelectedBackground else theme.rowBackground).c())
                .then(if (isSelected) Modifier.border(BorderStroke(1.5.dp, theme.primary.c()), shape) else Modifier)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lang.flag != 0) {
                Image(
                    painterResource(lang.flag),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(32.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(lang.label), color = theme.text.c(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (lang.nativeLabel != 0) {
                    Text(stringResource(lang.nativeLabel), color = theme.textSecondary.c(), fontSize = 12.sp)
                }
            }
            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = theme.primary.c(), unselectedColor = theme.textSecondary.c()),
            )
        }
    }
}
