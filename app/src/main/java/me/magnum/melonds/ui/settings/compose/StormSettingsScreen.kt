package me.magnum.melonds.ui.settings.compose

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import me.magnum.melonds.ui.common.StormTvCalibrationBackgroundLayer
import me.magnum.melonds.ui.common.TvCalibrationMode
import me.magnum.melonds.ui.settings.SettingsPage
import me.magnum.melonds.ui.theme.watermelon

/**
 * Pure Compose 12-page STORM DS Settings screen.
 * Reads and writes the exact same SharedPreferences keys as the legacy XML PreferenceFragments
 * so zero user settings are lost.
 */
@Composable
fun StormSettingsScreen(
    initialPage: SettingsPage = SettingsPage.HOME,
    launchedInGame: Boolean = false,
    lockInputMapping: Boolean = false,
    lockInputLayout: Boolean = false,
    lockVideoFiltering: Boolean = false,
    raIdentityLocked: Boolean = false,
    onReturnToGame: () -> Unit = {},
    onOpenInputSetup: () -> Unit = {},
    onOpenLayoutSelector: () -> Unit = {},
    onOpenMultiplayerHub: () -> Unit = {},
    onPickBiosDir: () -> Unit = {},
    onPickDsiBiosDir: () -> Unit = {},
    onPickSramDir: () -> Unit = {},
    onPickSaveStateCustomDir: () -> Unit = {},
    onPickRomSearchDir: () -> Unit = {},
    onCloseActivity: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    @Suppress("UNUSED_VARIABLE")
    val prefsRev = rememberPrefsRevision(prefs)
    val colors = watermelon
    val configuration = LocalConfiguration.current
    val isTabletTwoCol = configuration.screenWidthDp >= 600

    var currentPageName by rememberSaveable { mutableStateOf(initialPage.name) }
    val currentPage = remember(currentPageName) {
        runCatching { SettingsPage.valueOf(currentPageName) }.getOrDefault(SettingsPage.HOME)
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }

    val handleBack: () -> Unit = {
        when {
            searchOpen -> searchOpen = false
            currentPage == SettingsPage.GAMEPAD -> currentPageName = SettingsPage.CONTROLS.name
            currentPage == SettingsPage.HOME -> onCloseActivity()
            else -> currentPageName = SettingsPage.HOME.name
        }
    }
    BackHandler(onBack = handleBack)

    val tvBgEnabled = prefs.getBoolean("tv_calibration_background", false)
    val tvMode = TvCalibrationMode.fromId(prefs.getString("tv_calibration_mode", "off"))
    val isTvBgActive = tvBgEnabled && tvMode != TvCalibrationMode.OFF

    Box(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        StormTvCalibrationBackgroundLayer(
            mode = tvMode,
            enabled = isTvBgActive,
            isDarkTheme = colors.isDark,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isTvBgActive) Color.Transparent else colors.bg),
        ) {
            StormDsHeaderBar(
                currentPage = currentPage,
                launchedInGame = launchedInGame,
                onReturnToGame = onReturnToGame,
                onOpenSearch = { searchOpen = true },
                transparentBackground = isTvBgActive,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                when (currentPage) {
                    SettingsPage.HOME -> StormSettingsHomePage(
                        prefs = prefs,
                        isTabletTwoCol = isTabletTwoCol,
                        onNavigate = { currentPageName = it.name },
                    )
                    SettingsPage.SYSTEM -> StormSettingsSystemPage(
                        prefs = prefs,
                        onOpenMultiplayer = { currentPageName = SettingsPage.MULTIPLAYER.name },
                        onPickBiosDir = onPickBiosDir,
                        onPickDsiBiosDir = onPickDsiBiosDir,
                    )
                    SettingsPage.VIDEO -> StormSettingsVideoPage(
                        prefs = prefs,
                        lockFiltering = lockVideoFiltering,
                    )
                    SettingsPage.AUDIO -> StormSettingsAudioPage(prefs = prefs)
                    SettingsPage.CONTROLS -> StormSettingsControlsPage(
                        prefs = prefs,
                        lockInputMapping = lockInputMapping,
                        lockInputLayout = lockInputLayout,
                        onOpenInputSetup = onOpenInputSetup,
                        onOpenLayoutSelector = onOpenLayoutSelector,
                        onOpenGamepadPage = { currentPageName = SettingsPage.GAMEPAD.name },
                    )
                    SettingsPage.GAMEPAD -> StormSettingsGamepadPage(
                        prefs = prefs,
                        lockInputMapping = lockInputMapping,
                        onOpenInputSetup = onOpenInputSetup,
                    )
                    SettingsPage.SAVE_FILES -> StormSettingsSaveFilesPage(
                        prefs = prefs,
                        onPickSramDir = onPickSramDir,
                        onPickSaveStateCustomDir = onPickSaveStateCustomDir,
                    )
                    SettingsPage.MULTIPLAYER -> StormSettingsMultiplayerPage(
                        prefs = prefs,
                        onOpenMultiplayerHub = onOpenMultiplayerHub,
                    )
                    SettingsPage.RETRO_ACHIEVEMENTS -> StormSettingsRetroAchievementsPage(
                        prefs = prefs,
                        identityLocked = raIdentityLocked,
                    )
                    SettingsPage.LIBRARY -> StormSettingsLibraryPage(
                        prefs = prefs,
                        onPickRomSearchDir = onPickRomSearchDir,
                    )
                    SettingsPage.GENERAL -> StormSettingsGeneralPage(prefs = prefs)
                    SettingsPage.ABOUT -> StormSettingsAboutPage(prefs = prefs)
                }
            }

            StormDsBottomBackBar(
                onBack = handleBack,
                backgroundColor = if (isTvBgActive) Color.Transparent else colors.bg,
            )
        }
    }

    if (searchOpen) {
        StormSettingsSearchModal(
            onSelectItem = { item ->
                currentPageName = mapFragmentToSettingsPage(item.fragmentClassName).name
            },
            onDismiss = { searchOpen = false },
        )
    }
}

private fun mapFragmentToSettingsPage(fragmentClassName: String): SettingsPage {
    val simple = fragmentClassName.substringAfterLast('.')
    return when {
        "System" in simple || "Firmware" in simple -> SettingsPage.SYSTEM
        "Video" in simple -> SettingsPage.VIDEO
        "Audio" in simple -> SettingsPage.AUDIO
        "Input" in simple || "SoftInput" in simple -> SettingsPage.CONTROLS
        "SaveFiles" in simple -> SettingsPage.SAVE_FILES
        "RetroAchievements" in simple -> SettingsPage.RETRO_ACHIEVEMENTS
        "Roms" in simple -> SettingsPage.LIBRARY
        "About" in simple -> SettingsPage.ABOUT
        else -> SettingsPage.GENERAL
    }
}
