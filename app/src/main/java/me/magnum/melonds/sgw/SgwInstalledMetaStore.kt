package me.magnum.melonds.sgw

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.magnum.melonds.utils.FileUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SgwInstalledMetaStore @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) {
    companion object {
        private const val PREFS_NAME = "sgw_installed_meta"
        private const val KEY_META_MAP = "meta_by_uri_json"
    }

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val byUri = LinkedHashMap<String, SgwInstalledMeta>()
    private val byFileName = HashMap<String, SgwInstalledMeta>()
    private var loaded = false

    private val _metaFlow = MutableStateFlow<Map<String, SgwInstalledMeta>>(emptyMap())
    val metaFlow: StateFlow<Map<String, SgwInstalledMeta>> = _metaFlow.asStateFlow()

    fun getAll(): Map<String, SgwInstalledMeta> {
        synchronized(lock) {
            ensureLoadedLocked()
            return byUri.toMap()
        }
    }

    fun findByUri(uri: String): SgwInstalledMeta? {
        if (uri.isBlank()) return null
        synchronized(lock) {
            ensureLoadedLocked()
            return byUri[uri]
        }
    }

    fun findByFileName(fileName: String): SgwInstalledMeta? {
        val key = normalizeFileKey(fileName)
        if (key.isEmpty()) return null
        synchronized(lock) {
            ensureLoadedLocked()
            return byFileName[key]
        }
    }

    fun recordInstalled(meta: SgwInstalledMeta) {
        if (meta.romUri.isBlank()) return
        synchronized(lock) {
            ensureLoadedLocked()
            val cleanFileKey = normalizeFileKey(meta.fileName)
            if (cleanFileKey.isNotEmpty()) {
                val previous = byFileName[cleanFileKey]
                if (previous != null && previous.romUri != meta.romUri) {
                    byUri.remove(previous.romUri)
                }
            }
            byUri[meta.romUri] = meta
            rebuildFileNameIndexLocked()
            persistLocked()
            _metaFlow.value = byUri.toMap()
        }
    }

    fun removeByUri(uri: String) {
        if (uri.isBlank()) return
        synchronized(lock) {
            ensureLoadedLocked()
            if (byUri.remove(uri) != null) {
                rebuildFileNameIndexLocked()
                persistLocked()
                _metaFlow.value = byUri.toMap()
            }
        }
    }

    fun pruneMissingEntries() {
        val uris = synchronized(lock) {
            ensureLoadedLocked()
            byUri.keys.toList()
        }
        if (uris.isEmpty()) return
        val missing = uris.filterNot(::doesUriExist)
        if (missing.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            var changed = false
            for (uri in missing) {
                if (!doesUriExist(uri) && byUri.remove(uri) != null) {
                    changed = true
                }
            }
            if (changed) {
                rebuildFileNameIndexLocked()
                persistLocked()
                _metaFlow.value = byUri.toMap()
            }
        }
    }

    private fun doesUriExist(uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return false
        val scheme = uri.scheme
        if (scheme == "file" || scheme == null) {
            val path = uri.path ?: return false
            val f = File(path)
            return f.exists() && f.isFile && f.length() > 0L
        }
        val existsViaSaf = try {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize > 0L } ?: false
        } catch (_: Throwable) {
            false
        }
        if (existsViaSaf) return true
        val direct = runCatching { FileUtils.resolveDirectFileFromExternalStorageUri(uri) }.getOrNull()
        return direct != null && direct.exists() && direct.isFile && direct.length() > 0L
    }

    fun migrateUri(oldUri: String, newUri: String, updatedMeta: SgwInstalledMeta) {
        synchronized(lock) {
            ensureLoadedLocked()
            if (oldUri.isNotBlank() && oldUri != newUri) {
                byUri.remove(oldUri)
            }
            if (newUri.isNotBlank()) {
                byUri[newUri] = updatedMeta.copy(romUri = newUri)
            }
            rebuildFileNameIndexLocked()
            persistLocked()
            _metaFlow.value = byUri.toMap()
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_META_MAP, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(raw)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val uriKey = keys.next()
                    val obj = root.optJSONObject(uriKey) ?: continue
                    val meta = parseMeta(uriKey, obj) ?: continue
                    byUri[meta.romUri] = meta
                }
            }
        }
        rebuildFileNameIndexLocked()
        _metaFlow.value = byUri.toMap()
    }

    private fun rebuildFileNameIndexLocked() {
        byFileName.clear()
        for (meta in byUri.values) {
            val key = normalizeFileKey(meta.fileName)
            if (key.isNotEmpty()) {
                byFileName[key] = meta
            }
        }
    }

    private fun persistLocked() {
        val root = JSONObject()
        for ((uri, meta) in byUri) {
            root.put(uri, serializeMeta(meta))
        }
        prefs.edit().putString(KEY_META_MAP, root.toString()).apply()
    }

    private fun normalizeFileKey(fileName: String): String {
        return fileName.trim().lowercase(Locale.ROOT)
    }

    private fun serializeMeta(meta: SgwInstalledMeta): JSONObject {
        val regionsArray = JSONArray()
        meta.regions.forEach { regionsArray.put(it) }
        return JSONObject().apply {
            put("romUri", meta.romUri)
            put("fileName", meta.fileName)
            put("gameId", meta.gameId)
            put("releaseId", meta.releaseId)
            put("platform", meta.platform.name)
            put("platformId", meta.platform.platformId)
            put("version", meta.version)
            if (!meta.translationVersion.isNullOrBlank()) {
                put("translationVersion", meta.translationVersion)
            }
            put("regions", regionsArray)
            put("isTranslated", meta.isTranslated)
            if (!meta.md5.isNullOrBlank()) {
                put("md5", meta.md5)
            }
            if (!meta.crc.isNullOrBlank()) {
                put("crc", meta.crc)
            }
            if (!meta.coverUrl.isNullOrBlank()) {
                put("coverUrl", meta.coverUrl)
            }
        }
    }

    private fun parseMeta(uriKey: String, obj: JSONObject): SgwInstalledMeta? {
        val romUri = obj.optString("romUri", uriKey).trim()
        val gameId = obj.optInt("gameId", 0)
        if (romUri.isBlank() || gameId <= 0) return null
        val fileName = obj.optString("fileName", "").trim()
        val releaseId = obj.optInt("releaseId", 0)
        val platform = SgwPlatform.fromStoredNameOrId(
            storedName = obj.optString("platform", ""),
            platformId = obj.optInt("platformId", SgwPlatform.NDS.platformId),
        )
        val version = obj.optString("version", "").trim()
        val translationVersion = obj.optString("translationVersion", "").trim().takeIf { it.isNotBlank() }
        val regionsArr = obj.optJSONArray("regions")
        val regions = if (regionsArr != null) {
            buildList(regionsArr.length()) {
                for (i in 0 until regionsArr.length()) {
                    val r = regionsArr.optString(i, "").trim()
                    if (r.isNotEmpty()) add(r)
                }
            }
        } else {
            emptyList()
        }
        val isTranslated = obj.optBoolean("isTranslated", false)
        val md5 = obj.optString("md5", "").trim().takeIf { it.isNotBlank() }
        val crc = obj.optString("crc", "").trim().takeIf { it.isNotBlank() }
        val coverUrl = obj.optString("coverUrl", "").trim().takeIf { it.isNotBlank() }
        return SgwInstalledMeta(
            romUri = romUri,
            fileName = fileName,
            gameId = gameId,
            releaseId = releaseId,
            platform = platform,
            version = version,
            translationVersion = translationVersion,
            regions = regions,
            isTranslated = isTranslated,
            md5 = md5,
            crc = crc,
            coverUrl = coverUrl,
        )
    }
}
