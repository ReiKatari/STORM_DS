package me.magnum.melonds.domain.repositories

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.config.RomConfig
import me.magnum.melonds.domain.model.rom.RomDirectoryScanStatus
import me.magnum.melonds.domain.model.RomScanningStatus
import java.util.*
import kotlin.time.Duration

interface RomsRepository {
    companion object {
        private val defaultScanCompletionSequence = MutableStateFlow(0L).asStateFlow()
    }

    fun getRoms(): Flow<List<Rom>>
    fun getRomScanningStatus(): StateFlow<RomScanningStatus>
    fun observeRomDirectoryScanStatuses(): Flow<List<RomDirectoryScanStatus>>
    fun observeScanCompletionSequence(): StateFlow<Long> = defaultScanCompletionSequence
    suspend fun getRomAtPath(path: String): Rom?
    suspend fun getRomAtUri(uri: Uri): Rom?

    fun updateRomConfig(rom: Rom, romConfig: RomConfig)
    fun setRomLastPlayed(rom: Rom, lastPlayed: Date)
    fun addRomPlayTime(rom: Rom, playTime: Duration)
    fun setRomFavorite(rom: Rom, favorite: Boolean)
    fun rescanRoms()
    fun scanForChanges() = rescanRoms()
    fun invalidateRoms()
    suspend fun deleteRom(rom: Rom): Boolean = false
}
