package me.magnum.melonds.ui.romlist

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.preference.PreferenceManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import dagger.hilt.android.AndroidEntryPoint
import me.magnum.melonds.R
import me.magnum.melonds.common.Permission
import me.magnum.melonds.common.contracts.DirectoryPickerContract
import me.magnum.melonds.ui.common.WatermelonMark
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.MelonTheme
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.watermelon

@AndroidEntryPoint
class NoRomSearchDirectoriesFragment : Fragment() {
    companion object {
        private const val KEY_SHORTCUT_PICKER_MODE = "shortcut_picker_mode"

        fun newInstance(isShortcutPickerMode: Boolean = false): NoRomSearchDirectoriesFragment {
            return NoRomSearchDirectoriesFragment().apply {
                arguments = bundleOf(KEY_SHORTCUT_PICKER_MODE to isShortcutPickerMode)
            }
        }

        private val DOCUMENT_PICKER_PACKAGES = listOf(
            "com.google.android.documentsui",
            "com.android.documentsui",
        )
    }

    private val romListViewModel: RomListViewModel by activityViewModels()

    private val romPickerLauncher = registerForActivityResult(DirectoryPickerContract(Permission.READ_WRITE)) { uri ->
        if (uri != null) {
            romListViewModel.addRomSearchDirectory(uri)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val packageManager = requireActivity().packageManager
        val directoryPickerContract = DirectoryPickerContract(Permission.READ_WRITE)
        val directoryPickerIntent = directoryPickerContract.createIntent(requireContext(), null)
        val directoryPickerComponent = packageManager.resolveActivity(directoryPickerIntent, PackageManager.MATCH_DEFAULT_ONLY)

        val disabledFilePicker = if (directoryPickerComponent == null) findDisabledFilePicker() else null
        val pickerNotFound = directoryPickerComponent == null && disabledFilePicker == null
        val isPickerDisabled = disabledFilePicker != null

        val isShortcutPickerMode = arguments?.getBoolean(KEY_SHORTCUT_PICKER_MODE, false) ?: false
        val storageVolumes = me.magnum.melonds.utils.RemovableStorageHelper.listStorageVolumes(requireContext())

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MelonTheme {
                    NoDirectoriesScreen(
                        isPickerDisabled = isPickerDisabled,
                        pickerNotFound = pickerNotFound,
                        isShortcutPickerMode = isShortcutPickerMode,
                        storageVolumes = storageVolumes,
                        onVolumeClick = { volume ->
                            if (!pickerNotFound && !isPickerDisabled) {
                                romPickerLauncher.launch(volume.rootTreeUri)
                            }
                        },
                        onOpenSettings = {
                            val host = activity
                            if (host is RomListActivity) {
                                host.openSettings()
                            } else {
                                startActivity(Intent(requireContext(), me.magnum.melonds.ui.settings.SettingsActivity::class.java))
                            }
                        },
                        onOpenSingleRom = { (activity as? RomListActivity)?.openSingleRom() },
                        onActionClick = {
                            if (isPickerDisabled && disabledFilePicker != null) {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", disabledFilePicker.packageName, null)
                                }
                                startActivity(intent)
                            } else if (!pickerNotFound) {
                                romPickerLauncher.launch(null)
                            }
                        },
                    )
                }
            }
        }
    }

    private fun findDisabledFilePicker(): ApplicationInfo? {
        DOCUMENT_PICKER_PACKAGES.forEach {
            try {
                val appInfo = requireActivity().packageManager.getApplicationInfo(it, 0)
                if (!appInfo.enabled) {
                    return appInfo
                }
            } catch (e: PackageManager.NameNotFoundException) {
                // Ignore
            }
        }
        return null
    }
}

@Composable
private fun NoDirectoriesScreen(
    isPickerDisabled: Boolean,
    pickerNotFound: Boolean,
    isShortcutPickerMode: Boolean = false,
    storageVolumes: List<me.magnum.melonds.utils.StorageVolumeDescriptor> = emptyList(),
    onVolumeClick: (me.magnum.melonds.utils.StorageVolumeDescriptor) -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenSingleRom: () -> Unit = {},
    onActionClick: () -> Unit,
) {
    val colors = watermelon
    val onboardingCtx = androidx.compose.ui.platform.LocalContext.current
    val context = LocalContext.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var tvBgActive by remember {
        mutableStateOf(
            prefs.getBoolean("tv_calibration_background", false) &&
                prefs.getString("tv_calibration_mode", "off") != "off",
        )
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == "tv_calibration_background" || key == "tv_calibration_mode") {
                tvBgActive = sp.getBoolean("tv_calibration_background", false) &&
                    sp.getString("tv_calibration_mode", "off") != "off"
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    Surface(color = if (tvBgActive) Color.Transparent else colors.bg, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            // Unified Top Header identical to RomBrowserScreen
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 14.dp),
                ) {
                    WatermelonMark(height = 24.dp)
                    Spacer(Modifier.width(9.dp))
                    Row(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "STORM ",
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        )
                        Text(
                            text = "DS",
                            color = Color(0xFF00E5FF),
                            fontFamily = SpaceGrotesk,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(42.dp)) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.settings),
                            tint = colors.text2,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            }

            // Center Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                WatermelonMark(height = 76.dp)

                Spacer(Modifier.height(24.dp))

                Text(
                    text = if (pickerNotFound) {
                        stringResource(R.string.system_file_picker_not_found)
                    } else if (isPickerDisabled) {
                        stringResource(R.string.system_file_picker_not_enabled)
                    } else {
                        stringResource(R.string.no_rom_search_directory_specified)
                    },
                    color = colors.text2,
                    fontSize = 15.sp,
                    fontFamily = Manrope,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                )

                if (!pickerNotFound) {
                    Spacer(Modifier.height(28.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onActionClick,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                backgroundColor = Color(0xFF00E5FF),
                                contentColor = Color.Black,
                            ),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Icon(
                                Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Color.Black,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isPickerDisabled) {
                                    stringResource(R.string.file_picker_settings)
                                } else {
                                    stringResource(R.string.set_rom_directory)
                                },
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (!isShortcutPickerMode) {
                            androidx.compose.material.OutlinedButton(
                                onClick = onOpenSingleRom,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    backgroundColor = colors.surface2,
                                    contentColor = colors.text,
                                ),
                                border = androidx.compose.foundation.BorderStroke(1.dp, colors.line),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.action_open_single_rom),
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    color = colors.text,
                                )
                            }
                        }
                    }
                    if (!isShortcutPickerMode) {
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.material.OutlinedButton(
                            onClick = {
                                onboardingCtx.startActivity(Intent(onboardingCtx, me.magnum.melonds.ui.sgw.StormGamesWorldActivity::class.java))
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                backgroundColor = Color(0xFF00E5FF).copy(alpha = 0.14f),
                                contentColor = Color(0xFF00E5FF),
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sgw_store_title),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }

                    if (storageVolumes.isNotEmpty() && !isPickerDisabled) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            storageVolumes.take(3).forEach { vol ->
                                val volTitle = when (vol.kind) {
                                    me.magnum.melonds.utils.StorageVolumeKind.INTERNAL -> stringResource(R.string.storage_volume_internal)
                                    me.magnum.melonds.utils.StorageVolumeKind.MICRO_SD -> stringResource(R.string.storage_volume_microsd)
                                    me.magnum.melonds.utils.StorageVolumeKind.USB_OTG -> stringResource(R.string.storage_volume_usb)
                                }
                                androidx.compose.material.OutlinedButton(
                                    onClick = { onVolumeClick(vol) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        backgroundColor = colors.surface2,
                                        contentColor = colors.text,
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.line),
                                    modifier = Modifier.weight(1f).height(42.dp),
                                ) {
                                    Text(
                                        text = volTitle,
                                        fontFamily = Manrope,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                }
            }
        }
    }
}