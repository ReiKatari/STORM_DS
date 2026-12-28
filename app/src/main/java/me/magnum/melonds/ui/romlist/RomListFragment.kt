package me.magnum.melonds.ui.romlist

import me.magnum.melonds.extensions.showImmersive

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import me.magnum.melonds.domain.model.RomScanningStatus
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.repositories.SettingsRepository
import me.magnum.melonds.impl.RomSaveFileManager
import me.magnum.melonds.parcelables.RomParcelable
import me.magnum.melonds.R
import me.magnum.melonds.ui.romdetails.RomDetailsActivity
import me.magnum.melonds.ui.romlist.composables.RomBrowserScreen
import me.magnum.melonds.ui.romlist.composables.RomContextMenu
import me.magnum.melonds.ui.theme.MelonTheme

@AndroidEntryPoint
class RomListFragment : Fragment() {
    companion object {
        private const val KEY_ALLOW_ROM_CONFIGURATION = "allow_rom_configuration"
        private const val KEY_ROM_ENABLE_CRITERIA = "rom_enable_criteria"
        private const val KEY_SHORTCUT_PICKER_MODE = "shortcut_picker_mode"
        private const val KEY_PENDING_COVER_ROM = "pending_cover_rom"
        private const val KEY_PENDING_SAVE_IMPORT_ROM = "pending_save_import_rom"

        fun newInstance(
            allowRomConfiguration: Boolean,
            enableCriteria: RomEnableCriteria,
            isShortcutPickerMode: Boolean = false,
        ): RomListFragment {
            return RomListFragment().also {
                it.arguments = bundleOf(
                    KEY_ALLOW_ROM_CONFIGURATION to allowRomConfiguration,
                    KEY_ROM_ENABLE_CRITERIA to enableCriteria.toString(),
                    KEY_SHORTCUT_PICKER_MODE to isShortcutPickerMode,
                )
            }
        }
    }

    enum class RomEnableCriteria {
        ENABLE_ALL,
        ENABLE_NON_DSIWARE,
    }

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var romSaveFileManager: RomSaveFileManager
    @Inject lateinit var boxArtRepository: me.magnum.melonds.ui.romlist.boxart.BoxArtRepository

    private val romListViewModel: RomListViewModel by activityViewModels()
    private var pendingCoverRom: Rom? = null
    private val pickCustomCoverLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        val rom = pendingCoverRom
        pendingCoverRom = null
        if (uri != null && rom != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                val success = boxArtRepository.saveCustomCover(requireContext(), rom, uri)
                if (success) {
                    android.widget.Toast.makeText(requireContext(), R.string.custom_cover_updated, android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    android.widget.Toast.makeText(requireContext(), R.string.custom_cover_error, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    private var romSelectedListener: ((Rom) -> Unit)? = null
    private var pendingSaveImportRom: Rom? = null

    private val saveFileImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val rom = pendingSaveImportRom
        pendingSaveImportRom = null

        if (uri != null && rom != null) {
            validateAndConfirmSaveImport(rom, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isShortcutPickerMode = arguments?.getBoolean(KEY_SHORTCUT_PICKER_MODE, false) ?: false
        romListViewModel.setShortcutPickerMode(isShortcutPickerMode)
        if (savedInstanceState != null) {
            pendingCoverRom = androidx.core.os.BundleCompat.getParcelable(
                savedInstanceState,
                KEY_PENDING_COVER_ROM,
                RomParcelable::class.java,
            )?.rom
            pendingSaveImportRom = androidx.core.os.BundleCompat.getParcelable(
                savedInstanceState,
                KEY_PENDING_SAVE_IMPORT_ROM,
                RomParcelable::class.java,
            )?.rom
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingCoverRom?.let { outState.putParcelable(KEY_PENDING_COVER_ROM, RomParcelable(it)) }
        pendingSaveImportRom?.let { outState.putParcelable(KEY_PENDING_SAVE_IMPORT_ROM, RomParcelable(it)) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val allowRomConfiguration = arguments?.getBoolean(KEY_ALLOW_ROM_CONFIGURATION) ?: true
        val isShortcutPickerMode = arguments?.getBoolean(KEY_SHORTCUT_PICKER_MODE, false) ?: false

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MelonTheme {
                    val state by romListViewModel.browserState.collectAsState()
                    val scanningStatus by romListViewModel.romScanningStatus
                        .collectAsState(initial = RomScanningStatus.NOT_SCANNING)
                    val confirmedAchievementHashes by romListViewModel.confirmedAchievementHashes.collectAsState()
                    val isRaAuthenticated by romListViewModel.isRaAuthenticated.collectAsState()
                    val raCoverByHash by romListViewModel.raCoverByHash.collectAsState()
                    val boxArtByUri by romListViewModel.boxArtByUri.collectAsState()
                    val searchQuery by romListViewModel.searchQuery.collectAsState()
                    val sgwUpdatesByUri by romListViewModel.sgwUpdatesByUri.collectAsState()
                    val sgwCoverByUri by romListViewModel.sgwCoverByUri.collectAsState()
                    var contextRomUri by remember { mutableStateOf<String?>(null) }

                    val currentContextRom: Rom? = remember(contextRomUri, state.entries, state.continuePlaying) {
                        val target = contextRomUri ?: return@remember null
                        state.entries.firstNotNullOfOrNull {
                            (it as? RomBrowserEntry.RomItem)?.rom?.takeIf { r -> r.uri.toString() == target }
                        } ?: state.continuePlaying.firstOrNull { it.uri.toString() == target }
                    }

                    val checkAndLaunch = { rom: Rom ->
                        romSelectedListener?.invoke(rom)
                    }

                    val topContinueRom = state.continuePlaying.firstOrNull()
                    if (!isShortcutPickerMode) {
                        androidx.compose.runtime.LaunchedEffect(topContinueRom?.uri, topContinueRom?.lastPlayed) {
                            if (topContinueRom != null) {
                                me.magnum.melonds.ui.quickresume.QuickResumeStore.syncFromContinuePlaying(
                                    requireContext(),
                                    topContinueRom,
                                )
                            }
                        }
                    }

                    RomBrowserScreen(
                        state = state,
                        coverByHash = raCoverByHash,
                        boxArtByUri = boxArtByUri,
                        searchQuery = searchQuery,
                        sgwUpdatesByUri = if (isShortcutPickerMode) emptyMap() else sgwUpdatesByUri,
                        sgwCoverByUri = if (isShortcutPickerMode) emptyMap() else sgwCoverByUri,
                        onOpenSgwStore = { openUpdatesTab ->
                            val intent = android.content.Intent(requireContext(), me.magnum.melonds.ui.sgw.StormGamesWorldActivity::class.java)
                            if (openUpdatesTab) {
                                intent.putExtra(
                                    me.magnum.melonds.ui.sgw.StormGamesWorldActivity.EXTRA_INITIAL_TAB,
                                    me.magnum.melonds.ui.sgw.SgwStoreTab.UPDATES.name,
                                )
                            }
                            startActivity(intent)
                        },
                        allowConfiguration = allowRomConfiguration && !isShortcutPickerMode,
                        isShortcutPickerMode = isShortcutPickerMode,
                        scanningStatus = scanningStatus,
                        confirmedAchievementHashes = confirmedAchievementHashes,
                        isRaAuthenticated = isRaAuthenticated,
                        onFolderClick = {},
                        onRomClick = { rom ->
                            checkAndLaunch(rom)
                        },
                        onQuickResumeRom = { rom ->
                            if (!isShortcutPickerMode && (state.quickResumeHasSaveState ||
                                me.magnum.melonds.ui.quickresume.QuickResumeStore.getQuickSaveTimestamp(requireContext(), rom.uri.toString()) != null)
                            ) {
                                me.magnum.melonds.ui.quickresume.QuickResumeRequest.request(rom.uri)
                            }
                            checkAndLaunch(rom)
                        },
                        onRomLongPress = { rom ->
                            if (!isShortcutPickerMode) {
                                contextRomUri = rom.uri.toString()
                            }
                        },
                        onRomConfigClick = { rom ->
                            if (!isShortcutPickerMode) {
                                contextRomUri = rom.uri.toString()
                            }
                        },
                        onFilterSelected = { filter -> romListViewModel.setFilter(filter) },
                        onModFilterSelected = { modFilter -> romListViewModel.toggleModFilter(modFilter) },
                        onSortSelected = { mode -> romListViewModel.setRomSorting(mode) },
                        onNavigateUp = {},
                        onRefresh = {
                            romListViewModel.refreshRoms()
                            if (!isShortcutPickerMode) {
                                (activity as? RomListActivity)?.checkForUpdatesSilently()
                            }
                        },
                        onSearchQueryChanged = { query ->
                            romListViewModel.setRomSearchQuery(query)
                        },
                        onToggleViewMode = { romListViewModel.toggleViewMode() },
                        onBootFirmwareDs = { (activity as? RomListActivity)?.bootFirmware(me.magnum.melonds.domain.model.ConsoleType.DS) },
                        onBootFirmwareDsi = { (activity as? RomListActivity)?.bootFirmware(me.magnum.melonds.domain.model.ConsoleType.DSi) },
                        onOpenSingleRom = { (activity as? RomListActivity)?.openSingleRom() },
                        onRandomRom = { (activity as? RomListActivity)?.launchRandomRom() },
                        onCheckUpdates = { (activity as? RomListActivity)?.checkForUpdatesManually() },
                        onOpenSettings = { (activity as? RomListActivity)?.openSettings() },
                        onOpenPlayerStats = { (activity as? RomListActivity)?.openPlayerStats() },
                        onReportProblem = { (activity as? RomListActivity)?.reportProblem(topContinueRom) },
                        onRomVisible = { rom -> romListViewModel.requestBoxArt(rom) },
                        onFocusedRomChanged = { rom ->
                            (activity as? RomListActivity)?.onLibraryRomHighlighted(rom)
                        },
                        onDpadDownGateChanged = { gate ->
                            (activity as? RomListActivity)?.setRomBrowserDpadDownGate(gate)
                        },
                        onBlockFocusCycleChanged = { cycler ->
                            (activity as? RomListActivity)?.setRomBrowserFocusBlockCycler(cycler)
                        },
                    )

                    if (!isShortcutPickerMode) {
                        RomContextMenu(
                            rom = currentContextRom,
                            onDismiss = { contextRomUri = null },
                            onToggleFavorite = { rom -> romListViewModel.toggleFavorite(rom) },
                            onShowDetails = { rom -> openRomDetails(rom) },
                            onSendSaveFile = { rom -> shareSaveFile(rom) },
                            onImportSaveFile = { rom -> requestSaveFileImport(rom) },
                            onLaunchRom = { rom -> checkAndLaunch(rom) },
                            onPickCustomCover = { rom ->
                                pendingCoverRom = rom
                                pickCustomCoverLauncher.launch("image/*")
                            },
                            onClearCustomCover = { rom ->
                                viewLifecycleOwner.lifecycleScope.launch {
                                    val success = boxArtRepository.clearCustomCover(requireContext(), rom)
                                    if (success) {
                                        android.widget.Toast.makeText(requireContext(), R.string.custom_cover_removed, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onDeleteGame = { rom ->
                                viewLifecycleOwner.lifecycleScope.launch {
                                    val deleted = romListViewModel.deleteRom(rom)
                                    val msg = if (deleted) {
                                        getString(R.string.rom_delete_success, rom.config.customName ?: rom.name)
                                    } else {
                                        getString(R.string.rom_delete_failed, rom.config.customName ?: rom.name)
                                    }
                                    android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun openRomDetails(rom: Rom) {
        val intent = Intent(requireContext(), RomDetailsActivity::class.java).apply {
            putExtra(RomDetailsActivity.KEY_ROM, RomParcelable(rom))
        }
        startActivity(intent)
    }

    private fun shareSaveFile(rom: Rom) {
        viewLifecycleOwner.lifecycleScope.launch {
            val sharedSaveFile = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.prepareShareFile(rom)
                }
            }.getOrElse {
                Toast.makeText(requireContext(), R.string.rom_save_file_share_failed, Toast.LENGTH_LONG).show()
                return@launch
            }

            if (sharedSaveFile == null) {
                Toast.makeText(requireContext(), R.string.rom_save_file_missing, Toast.LENGTH_LONG).show()
                return@launch
            }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, sharedSaveFile.uri)
                putExtra(Intent.EXTRA_TITLE, sharedSaveFile.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newUri(requireContext().contentResolver, sharedSaveFile.fileName, sharedSaveFile.uri)
            }
            val chooser = Intent.createChooser(shareIntent, getString(R.string.rom_save_file_share_chooser))
            runCatching { startActivity(chooser) }
                .onFailure {
                    Toast.makeText(requireContext(), R.string.rom_save_file_share_failed, Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun requestSaveFileImport(rom: Rom) {
        pendingSaveImportRom = rom
        saveFileImportLauncher.launch(arrayOf("*/*"))
    }

    private fun validateAndConfirmSaveImport(rom: Rom, sourceUri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val isPlausibleSaveFile = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.isPlausibleSaveFile(sourceUri)
                }
            }.getOrDefault(false)

            if (!isPlausibleSaveFile) {
                Toast.makeText(requireContext(), R.string.rom_save_file_import_invalid, Toast.LENGTH_LONG).show()
                return@launch
            }

            AlertDialog.Builder(requireContext(), R.style.WatermelonAlertDialog)
                .setTitle(R.string.rom_save_file_import_title)
                .setMessage(getString(R.string.rom_save_file_import_message, rom.config.customName ?: rom.name))
                .setPositiveButton(android.R.string.ok) { _, _ -> importSaveFile(rom, sourceUri) }
                .setNegativeButton(android.R.string.cancel, null)
                .create().showImmersive()
        }
    }

    private fun importSaveFile(rom: Rom, sourceUri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.importSaveFile(rom, sourceUri)
                }
            }
            val message = if (result.isSuccess) {
                R.string.rom_save_file_import_success
            } else {
                R.string.rom_save_file_import_failed
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        romListViewModel.refreshAuthenticationState()
        romListViewModel.refreshSavesStatus()
    }

    fun setRomSelectedListener(listener: (Rom) -> Unit) {
        romSelectedListener = listener
    }
}
