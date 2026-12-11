package com.zachgrosser.memo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightProgressBar
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SOURCE_URL = "https://github.com/zachgrosser/light-phone-memo"

data class StorageUse(
    val storage: StorageInfo? = null,
    val recordingCount: Int = 0,
    val recordingBytes: Long = 0,
)

class SettingsScreen(sealedActivity: SealedLightActivity) : SimpleLightScreen<Unit>(sealedActivity) {

    private val settings by lazy { MemoSettings(lightContext.dataStore) }

    @Composable
    override fun Content() {
        var use by remember { mutableStateOf(StorageUse()) }
        val quality by settings.quality.collectAsState(initial = null)
        LaunchedEffect(Unit) {
            use = withContext(Dispatchers.IO) {
                val files = recordingStore(lightContext.filesDir).files()
                StorageUse(
                    storage = storageInfo(lightContext.filesDir),
                    recordingCount = files.size,
                    recordingBytes = files.sumOf { it.length() },
                )
            }
        }
        MemoTheme {
            SettingsContent(
                quality = quality,
                use = use,
                onQuality = { navigateTo({ QualityScreen(it) }) },
                onBack = { goBack() },
            )
        }
    }
}

@Composable
internal fun SettingsContent(quality: Quality?, use: StorageUse, onQuality: () -> Unit, onBack: () -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(leftButton = backButton(onBack), center = LightTopBarCenter.Text("Settings"))
        LightScrollView(modifier = Modifier.weight(1f).fillMaxWidth().padding(start = unit)) {
            quality?.let { SettingRow(label = "Quality", value = it.label, onClick = onQuality) }

            ListHeading("Storage")
            use.storage?.let { storage ->
                Note(storage.describe())
                Box(modifier = Modifier.padding(end = unit, top = unit * 0.25f, bottom = unit * 0.75f)) {
                    LightProgressBar(colors = LightThemeTokens.colors, progress = 1f - storage.freeFraction)
                }
                quality?.let { Note("Room for ${recordingTimeLeft(storage, it)} of recording at ${it.label.lowercase()} quality.") }
                Note(
                    when (use.recordingCount) {
                        0 -> "No recordings yet."
                        1 -> "1 recording, using ${formatBytes(use.recordingBytes)}."
                        else -> "${use.recordingCount} recordings, using ${formatBytes(use.recordingBytes)}."
                    },
                )
                Note("Memo warns when 10% of storage is left, and stops recording at 2% so the phone keeps working.")
            }

            ListHeading("Privacy")
            Note(
                "Recordings always stay on this phone. Memo has no internet access: nothing is uploaded, " +
                    "and there are no accounts, ads or tracking.",
            )
            Note(
                "To copy a recording to a computer, use Light's Tool Manager over your own Wi-Fi " +
                    "(a recording's Share option explains how).",
            )

            ListHeading("Memo")
            Note("Version ${BuildConfig.VERSION_NAME}. Open source under the MIT License: $SOURCE_URL")
            Spacer(Modifier.height(unit))
        }
    }
}

val Quality.label: String
    get() = when (this) {
        Quality.Standard -> "Standard"
        Quality.Lossless -> "Lossless"
    }

class QualityScreen(sealedActivity: SealedLightActivity) : SimpleLightScreen<Unit>(sealedActivity) {

    private val settings by lazy { MemoSettings(lightContext.dataStore) }

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        MemoTheme {
            QualityContent(
                onChoose = { quality ->
                    scope.launch {
                        settings.setQuality(quality)
                        goBack()
                    }
                },
                onBack = { goBack() },
            )
        }
    }
}

@Composable
internal fun QualityContent(onChoose: (Quality) -> Unit, onBack: () -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(leftButton = backButton(onBack), center = LightTopBarCenter.Text("Quality"))
        LightScrollView(modifier = Modifier.weight(1f).fillMaxWidth().padding(start = unit)) {
            ListRow(
                title = "Standard",
                onClick = { onChoose(Quality.Standard) },
                detail = "Smaller files for everyday notes. AAC (.m4a), about 0.5 MB a minute.",
            )
            ListRow(
                title = "Lossless",
                onClick = { onChoose(Quality.Lossless) },
                detail = "For editing or keeping. WAV (.wav), about 5 MB a minute.",
            )
            Spacer(Modifier.height(unit))
        }
    }
}
