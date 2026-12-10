package me.magnum.melonds.ui.romlist.composables

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import kotlin.math.absoluteValue
import kotlin.time.Duration

import me.magnum.melonds.ui.romlist.RomDisplayNameManager

val DsBoxArtAspectRatio: Float = 512f / 458f

fun romDisplayName(rom: Rom): String {
    if (!rom.config.customName.isNullOrBlank()) {
        return rom.config.customName!!
    }
    if (RomDisplayNameManager.currentMode == "internal_name" && rom.name.isNotBlank()) {
        return rom.name
    }
    val fileBase = rom.fileName.substringBeforeLast('.').replace('_', ' ').replace(Regex("""\s+"""), " ").trim()
    if (fileBase.isNotBlank()) {
        return fileBase
    }
    return rom.name
}

fun romInitials(title: String): String {
    val words = title.split(' ', '-', ':', '_').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
    return when {
        words.isEmpty() -> title.take(1).uppercase()
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

fun romGradient(title: String): Brush {
    val hash = title.hashCode()
    val h1 = (hash.absoluteValue % 360).toFloat()
    val h2 = ((hash / 360).absoluteValue % 360).toFloat()
    val start = Color.hsl(h1, 0.68f, 0.47f)
    val end = Color.hsl(h2, 0.60f, 0.26f)
    return Brush.linearGradient(colors = listOf(start, end))
}

fun romPlatformLabel(rom: Rom): String = when {
    rom.isDsiWareTitle ||
        rom.isInstalledDsiWareShortcut -> "Nintendo DSiWare"
    rom.fileName.endsWith(".dsi", ignoreCase = true) -> "Nintendo DSi"
    rom.isDsiEnhanced -> "Nintendo DSi Enhanced"
    else -> "Nintendo DS"
}

fun resolveRomRegionBadge(rom: Rom): Pair<String, String>? {
    val candidates = listOf(rom.fileName, rom.name, rom.uri.lastPathSegment.orEmpty())
    for (raw in candidates) {
        val s = raw.uppercase()
        if (s.containsAny("(USA", "[USA", " (U)", " [U]", "(US)", "[US]", " USA.", " USA ", "_USA_", "-USA-", "(USA,", "[USA,", "(EN,JA,FR,DE,ES,IT)", "(EN,ES)", "(EN,FR)")) {
            return "🇺🇸" to "USA"
        }
        if (s.containsAny("(EUROPE", "[EUROPE", "(EUR", "[EUR", " (E)", " [E]", "(EU)", "[EU]", " EUR.", " EUR ", "_EUR_", "-EUR-", "(EN)", "[EN]", "(EN,", "[EN,", "EUROPEAN", "PAL")) {
            return "🇪🇺" to "EUR"
        }
        if (s.containsAny("(JAPAN", "[JAPAN", "(JAP", "[JAP", "(JPN", "[JPN", " (J)", " [J]", "(JP)", "[JP]", " JPN.", " JPN ", "_JPN_", "-JPN-", "NTSC-J")) {
            return "🇯🇵" to "JPN"
        }
        if (s.containsAny("(KOREA", "[KOREA", "(KOR", "[KOR", " (K)", " [K]", "(KO)", "[KO]", " KOR.", " KOR ")) {
            return "🇰🇷" to "KOR"
        }
        if (s.containsAny("(CHINA", "[CHINA", "(CHN", "[CHN", " (C)", " [C]", "(ZH)", "[ZH]", " CHN.", " CHN ")) {
            return "🇨🇳" to "CHN"
        }
        if (s.containsAny("(GERMANY", "[GERMANY", "(GER", "[GER", " (DE)", " [DE]", "(DE,", "[DE,")) {
            return "🇩🇪" to "GER"
        }
        if (s.containsAny("(FRANCE", "[FRANCE", "(FRA", "[FRA", " (FR)", " [FR]", "(FR,", "[FR,")) {
            return "🇫🇷" to "FRA"
        }
        if (s.containsAny("(ITALY", "[ITALY", "(ITA", "[ITA", " (IT)", " [IT]", "(IT,", "[IT,")) {
            return "🇮🇹" to "ITA"
        }
        if (s.containsAny("(SPAIN", "[SPAIN", "(SPA", "[SPA", " (ES)", " [ES]", "(ES,", "[ES,")) {
            return "🇪🇸" to "SPA"
        }
        if (s.containsAny("(RUSSIA", "[RUSSIA", "(RUS", "[RUS", " (RU)", " [RU]", "(RU,", "[RU,")) {
            return "🇷🇺" to "RUS"
        }
        if (s.containsAny("(AUSTRALIA", "[AUSTRALIA", "(AUS", "[AUS", " (AU)", " [AU]")) {
            return "🇦🇺" to "AUS"
        }
        if (s.containsAny("(WORLD", "[WORLD", "(GLOBAL", "[GLOBAL", "(WLD", "[WLD", " (W)", " [W]", "(WW", "[WW", " WW.", " WW ")) {
            return "🌐" to "WW"
        }
    }
    return "🌐" to "WW"
}

private fun String.containsAny(vararg terms: String): Boolean {
    return terms.any { this.contains(it) }
}

fun resolveRomRegionFlag(rom: Rom): String {
    return resolveRomRegionBadge(rom)?.first ?: ""
}

@Composable
fun RegionBadge(
    flag: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.40f))
            .padding(horizontal = 4.5.dp, vertical = 2.dp),
    ) {
        Text(
            text = flag,
            fontSize = 10.5.sp,
            lineHeight = 11.sp,
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = code,
            color = Color(0xFFE2E8F0),
            fontFamily = WatermelonMono,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        )
    }
}

fun formatHoursLabel(context: Context, duration: Duration): String {
    if (duration == Duration.ZERO) return ""
    val hours = duration.inWholeHours.toInt()
    val minutes = (duration.inWholeMinutes % 60).toInt()
    return when {
        hours > 0 -> context.getString(me.magnum.melonds.R.string.feature_stats_time_hm, hours, minutes)
        minutes > 0 -> context.getString(me.magnum.melonds.R.string.feature_stats_time_m, minutes)
        else -> context.getString(me.magnum.melonds.R.string.feature_stats_time_less_than_min)
    }
}

fun romIconRequest(context: Context, rom: Rom): ImageRequest {
    return ImageRequest.Builder(context)
        .data(rom)
        .memoryCacheKey("rom-icon:${rom.uri}")
        .diskCacheKey("rom-icon:${rom.uri}")
        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
        .crossfade(false)
        .build()
}

@Composable
fun PlatformBadge(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 8.sp,
) {
    val (bgColor, fgColor) = when (text) {
        "Nintendo DSiWare", "DSiWare" -> Color(0xFF6200EA).copy(alpha = 0.70f) to Color(0xFFE1BEE7)
        "Nintendo DSi Enhanced", "DSi+" -> Color(0xFFD97706).copy(alpha = 0.80f) to Color(0xFFFEF3C7)
        "Nintendo DSi", "DSi" -> Color(0xFF00695C).copy(alpha = 0.75f) to Color(0xFF80E27E)
        else -> Color.Black.copy(alpha = 0.55f) to Color.White
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .padding(horizontal = 4.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = text,
            fontFamily = WatermelonMono,
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            letterSpacing = 0.5.sp,
        )
    }
}

private const val MAX_FAILED_COVER_URLS = 1000
private val failedCoverUrls = LinkedHashSet<String>()

private fun isFailedCoverUrl(url: String?): Boolean {
    if (url == null) return false
    return synchronized(failedCoverUrls) {
        failedCoverUrls.contains(url)
    }
}

private fun markFailedCoverUrl(url: String) {
    synchronized(failedCoverUrls) {
        if (failedCoverUrls.contains(url)) return
        while (failedCoverUrls.size >= MAX_FAILED_COVER_URLS) {
            val iterator = failedCoverUrls.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            } else {
                break
            }
        }
        failedCoverUrls.add(url)
    }
}

internal data class CoverPrefsSnapshot(
    val isScraperEnabled: Boolean = true,
    val isGameTdb2dEnabled: Boolean = true,
    val isGameTdb3dEnabled: Boolean = false,
    val isRaCoversEnabled: Boolean = false,
)

internal object CoverPrefsObserver {
    private val initialized = java.util.concurrent.atomic.AtomicBoolean(false)
    private val state = kotlinx.coroutines.flow.MutableStateFlow(CoverPrefsSnapshot())
    private var sharedListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun flow(context: Context): kotlinx.coroutines.flow.StateFlow<CoverPrefsSnapshot> {
        if (initialized.compareAndSet(false, true)) {
            val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            fun readSnapshot(sp: android.content.SharedPreferences) = CoverPrefsSnapshot(
                isScraperEnabled = sp.getBoolean("rom_gametdb_covers_enabled", true),
                isGameTdb2dEnabled = sp.getBoolean("rom_gametdb_2d_covers_enabled", true),
                isGameTdb3dEnabled = sp.getBoolean("rom_gametdb_3d_covers_enabled", false),
                isRaCoversEnabled = sp.getBoolean("rom_ra_covers_enabled", false),
            )
            state.value = readSnapshot(prefs)
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                if (key == "rom_gametdb_covers_enabled" ||
                    key == "rom_gametdb_2d_covers_enabled" ||
                    key == "rom_gametdb_3d_covers_enabled" ||
                    key == "rom_ra_covers_enabled"
                ) {
                    state.value = readSnapshot(sp)
                }
            }
            sharedListener = listener
            prefs.registerOnSharedPreferenceChangeListener(listener)
        }
        return state
    }
}

fun getGameTdbCover3dUrl(rom: Rom): String? {
    val cleanedGameCode = rom.gameCode.trim().uppercase()
        .removePrefix("NTR-").removePrefix("TWL-").removePrefix("USG-")
        .substringBefore('-')
    val code = when {
        cleanedGameCode.length == 4 && cleanedGameCode.all { it.isLetterOrDigit() } -> cleanedGameCode
        rom.name.length == 4 && rom.name.all { it.isLetterOrDigit() } -> rom.name.uppercase()
        else -> null
    } ?: return null

    val clean = rom.fileName.uppercase()
    val fourthChar = code.getOrNull(3)?.uppercaseChar()
    val region = when {
        fourthChar == 'E' -> "US"
        fourthChar == 'J' -> "JA"
        fourthChar == 'K' -> "KO"
        clean.contains("JAP") || clean.contains("JPN") || clean.contains("(J)") -> "JA"
        clean.contains("EUR") || clean.contains("(E)") -> "EN"
        clean.contains("USA") || clean.contains("(U)") -> "US"
        fourthChar == 'P' || fourthChar == 'X' || fourthChar == 'Y' || fourthChar == 'Z' || fourthChar == 'D' || fourthChar == 'F' || fourthChar == 'I' || fourthChar == 'S' || fourthChar == 'U' -> "EN"
        else -> "US"
    }
    val url = if (!code.startsWith("NDS", true)) "https://art.gametdb.com/ds/box/$region/$code.png" else null
    return if (url != null && !isFailedCoverUrl(url)) url else null
}

fun getGameTdbCover2dUrl(rom: Rom): String? {
    val cleanedGameCode = rom.gameCode.trim().uppercase()
        .removePrefix("NTR-").removePrefix("TWL-").removePrefix("USG-")
        .substringBefore('-')
    val code = when {
        cleanedGameCode.length == 4 && cleanedGameCode.all { it.isLetterOrDigit() } -> cleanedGameCode
        rom.name.length == 4 && rom.name.all { it.isLetterOrDigit() } -> rom.name.uppercase()
        else -> null
    } ?: return null

    val clean = rom.fileName.uppercase()
    val fourthChar = code.getOrNull(3)?.uppercaseChar()
    val region = when {
        fourthChar == 'E' -> "US"
        fourthChar == 'J' -> "JA"
        fourthChar == 'K' -> "KO"
        clean.contains("JAP") || clean.contains("JPN") || clean.contains("(J)") -> "JA"
        clean.contains("EUR") || clean.contains("(E)") -> "EN"
        clean.contains("USA") || clean.contains("(U)") -> "US"
        fourthChar == 'P' || fourthChar == 'X' || fourthChar == 'Y' || fourthChar == 'Z' || fourthChar == 'D' || fourthChar == 'F' || fourthChar == 'I' || fourthChar == 'S' || fourthChar == 'U' -> "EN"
        else -> "US"
    }
    val url = if (!code.startsWith("NDS", true)) "https://art.gametdb.com/ds/coverM/$region/$code.jpg" else null
    return if (url != null && !isFailedCoverUrl(url)) url else null
}

@Composable
fun WatermelonRomArt(
    rom: Rom,
    boxArtUrl: String?,
    raCoverUrl: String?,
    modifier: Modifier = Modifier,
    sgwCoverUrl: String? = null,
    initialsFontSize: TextUnit = 44.sp,
    contentScale: ContentScale = ContentScale.Crop,
    boxArtLoading: Boolean = false,
    onArtLoadedChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val boxArtRepository = remember(context) {
        runCatching { me.magnum.melonds.di.entrypoint.BoxArtEntryPoint.resolve(context).boxArtRepository() }.getOrNull()
    }
    var coverUpdateVersion by remember(rom.uri) { mutableIntStateOf(0) }
    val customCover by produceState<java.io.File?>(initialValue = null, rom.uri, rom.fileName, coverUpdateVersion) {
        value = withContext(Dispatchers.IO) {
            boxArtRepository?.getCustomCoverFile(rom)
        }
    }
    val gameTdbUrl = remember(rom.fileName, rom.gameCode) { getGameTdbCover3dUrl(rom) }
    val gameTdb2dUrl = remember(rom.fileName, rom.gameCode) { getGameTdbCover2dUrl(rom) }
    var gameTdbFailed by remember(rom.uri) { mutableStateOf(gameTdbUrl == null || isFailedCoverUrl(gameTdbUrl)) }
    var gameTdb2dFailed by remember(rom.uri) { mutableStateOf(gameTdb2dUrl == null || isFailedCoverUrl(gameTdb2dUrl)) }
    var boxArtFailed by remember(rom.uri, boxArtUrl, coverUpdateVersion) { mutableStateOf(boxArtUrl == null || isFailedCoverUrl(boxArtUrl)) }
    var raFailed by remember(rom.uri, raCoverUrl) { mutableStateOf(raCoverUrl == null || isFailedCoverUrl(raCoverUrl)) }
    var sgwCoverFailed by remember(rom.uri, sgwCoverUrl) { mutableStateOf(sgwCoverUrl == null || isFailedCoverUrl(sgwCoverUrl)) }
    var artLoaded by remember(rom.uri, boxArtUrl, raCoverUrl, sgwCoverUrl, customCover, coverUpdateVersion) { mutableStateOf(false) }

    LaunchedEffect(boxArtRepository, rom.uri) {
        val targetUri = rom.uri.toString()
        boxArtRepository?.coverUpdates?.collect { (uri, _) ->
            if (uri == targetUri) {
                coverUpdateVersion++
            }
        }
    }

    val coverPrefs by CoverPrefsObserver.flow(context).collectAsState()
    val isScraperEnabled = coverPrefs.isScraperEnabled
    val isGameTdb2dEnabled = coverPrefs.isGameTdb2dEnabled
    val isGameTdb3dEnabled = coverPrefs.isGameTdb3dEnabled
    val isRaCoversEnabled = coverPrefs.isRaCoversEnabled

    val isRaPlaceholder = raCoverUrl != null && (
        raCoverUrl.contains("/Images/000001") ||
        raCoverUrl.contains("/Images/000000") ||
        raCoverUrl.endsWith("000001.png") ||
        raCoverUrl.endsWith("000000.png")
    )
    val isLocalFileBoxArt = boxArtUrl?.startsWith("file://", ignoreCase = true) == true
    val isSgwBoxArtUrl = boxArtUrl?.contains("stormgamesworld.ru", ignoreCase = true) == true ||
        boxArtUrl?.contains("storm-games.world", ignoreCase = true) == true
    val activeModel: Any? = when {
        customCover != null -> customCover
        isLocalFileBoxArt && !boxArtFailed -> boxArtUrl
        isRaCoversEnabled && raCoverUrl != null && !isRaPlaceholder && !raFailed && !isFailedCoverUrl(raCoverUrl) -> raCoverUrl
        isGameTdb3dEnabled && gameTdbUrl != null && !gameTdbFailed && !isFailedCoverUrl(gameTdbUrl) -> gameTdbUrl
        isGameTdb2dEnabled && gameTdb2dUrl != null && !gameTdb2dFailed && !isFailedCoverUrl(gameTdb2dUrl) -> gameTdb2dUrl
        (isScraperEnabled || isSgwBoxArtUrl) && boxArtUrl != null && !boxArtFailed && !isFailedCoverUrl(boxArtUrl) -> boxArtUrl
        sgwCoverUrl != null && !sgwCoverFailed && !isFailedCoverUrl(sgwCoverUrl) -> sgwCoverUrl
        else -> null
    }

    LaunchedEffect(activeModel) {
        if (activeModel == null) {
            artLoaded = false
            onArtLoadedChanged(false)
        }
    }

    val title = romDisplayName(rom)
    Box(modifier = modifier.background(romGradient(title))) {
        if (!artLoaded) {
            Text(
                text = romInitials(title),
                color = Color.White.copy(alpha = 0.18f),
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = initialsFontSize,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Instant baseline cartridge icon layer (loaded from persistent cache so tiles are never blank)
        AsyncImage(
            model = romIconRequest(context, rom),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.None,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(),
        )

        if (activeModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(activeModel)
                    .crossfade(true)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                    .listener(
                        onSuccess = { _, _ ->
                            artLoaded = true
                            onArtLoadedChanged(true)
                        },
                        onError = { _, errorResult ->
                            val httpCode = (errorResult.throwable as? coil.network.HttpException)?.response?.code
                            if (activeModel is String && httpCode == 404) {
                                markFailedCoverUrl(activeModel)
                            }
                            if (activeModel == gameTdbUrl) {
                                gameTdbFailed = true
                            } else if (activeModel == gameTdb2dUrl) {
                                gameTdb2dFailed = true
                            } else if (activeModel == boxArtUrl) {
                                boxArtFailed = true
                                if (sgwCoverUrl == boxArtUrl) {
                                    sgwCoverFailed = true
                                }
                            } else if (activeModel == sgwCoverUrl) {
                                sgwCoverFailed = true
                            } else if (activeModel == raCoverUrl) {
                                raFailed = true
                            }
                            artLoaded = false
                            onArtLoadedChanged(false)
                        },
                    )
                    .build(),
                contentDescription = title,
                contentScale = contentScale,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        }
        ScanlinesOverlay()
    }
}

@Composable
fun RomMiniIcon(
    rom: Rom,
    raCoverUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
) {
    val title = romDisplayName(rom)
    val context = LocalContext.current
    val shape = CircleShape

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(romGradient(title)),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = romIconRequest(context, rom),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun ScanlinesOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.12f),
                    )
                )
            )
    )
}
