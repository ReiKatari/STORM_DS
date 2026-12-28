package me.magnum.melonds.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.RomFilter
import me.magnum.melonds.sgw.SgwPlatform
import me.magnum.melonds.ui.sgw.SgwStoreTab
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.watermelon

data class StormDropdownOption<T>(
    val value: T,
    val label: String,
    @DrawableRes val iconRes: Int = 0,
    val iconVector: ImageVector? = null,
)

@Composable
fun <T> StormIconDropdown(
    options: List<StormDropdownOption<T>>,
    selected: T,
    onSelected: (T) -> Unit,
    accentColor: Color = watermelon.green,
    compact: Boolean = false,
    isActive: Boolean = false,
    iconOnlyTrigger: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    var expanded by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.value == selected } ?: options.firstOrNull()

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (iconOnlyTrigger) 40.dp else if (compact) 32.dp else 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface2)
                .border(1.dp, if (expanded || isActive) accentColor else colors.line, RoundedCornerShape(10.dp))
                .clickable { expanded = true }
                .padding(horizontal = if (iconOnlyTrigger) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (iconOnlyTrigger) {
                Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
            } else {
                Arrangement.spacedBy(7.dp)
            },
        ) {
            if (current != null) {
                val triggerIconSize = if (iconOnlyTrigger) 24.dp else if (compact) 16.dp else 18.dp
                if (current.iconVector != null) {
                    Icon(
                        imageVector = current.iconVector,
                        contentDescription = if (iconOnlyTrigger) current.label else null,
                        tint = accentColor,
                        modifier = Modifier.size(triggerIconSize),
                    )
                } else if (current.iconRes != 0) {
                    Image(
                        painter = painterResource(current.iconRes),
                        contentDescription = if (iconOnlyTrigger) current.label else null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(triggerIconSize),
                    )
                }
                if (!iconOnlyTrigger) {
                    Text(
                        text = current.label,
                        color = colors.text,
                        fontFamily = Manrope,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = colors.text2,
                modifier = Modifier.size(if (iconOnlyTrigger) 16.dp else 18.dp),
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(colors.surface),
        ) {
            me.magnum.melonds.extensions.StormPopupImmersiveEffect()
            options.forEach { opt ->
                val isSelected = opt.value == selected
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onSelected(opt.value)
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp),
                    ) {
                        if (opt.iconVector != null) {
                            Icon(
                                imageVector = opt.iconVector,
                                contentDescription = null,
                                tint = if (isSelected) accentColor else colors.text2,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (opt.iconRes != 0) {
                            Image(
                                painter = painterResource(opt.iconRes),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = opt.label,
                            color = if (isSelected) accentColor else colors.text,
                            fontFamily = Manrope,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@DrawableRes
fun romFilterIconRes(filter: RomFilter): Int = when (filter) {
    RomFilter.ALL -> R.drawable.ic_cat_all_games
    RomFilter.FAVORITES -> R.drawable.ic_cat_favorites
    RomFilter.RECENTLY_PLAYED -> R.drawable.ic_cat_recent
    RomFilter.UNPLAYED -> R.drawable.ic_cat_unplayed
    RomFilter.HAS_SAVES -> R.drawable.ic_cat_saves
    RomFilter.DS_ONLY -> R.drawable.ic_plat_nds
    RomFilter.DSI_ENHANCED_ONLY -> R.drawable.ic_plat_ndsi_enhanced
    RomFilter.DSI -> R.drawable.ic_plat_ndsi
    RomFilter.DSIWARE -> R.drawable.ic_plat_ndsiware
    RomFilter.WITH_RETRO_ACHIEVEMENTS -> R.drawable.ic_cat_achievements
}

@DrawableRes
fun sgwPlatformIconRes(platform: SgwPlatform): Int = when (platform) {
    SgwPlatform.NDS -> R.drawable.ic_plat_nds
    SgwPlatform.DSI -> R.drawable.ic_plat_ndsi
    SgwPlatform.DSIWARE -> R.drawable.ic_plat_ndsiware
    SgwPlatform.DSI_ENHANCED -> R.drawable.ic_plat_ndsi_enhanced
}

@DrawableRes
fun sgwStoreTabIconRes(tab: SgwStoreTab): Int = when (tab) {
    SgwStoreTab.ALL -> R.drawable.ic_plat_all
    SgwStoreTab.NDS -> R.drawable.ic_plat_nds
    SgwStoreTab.DSI -> R.drawable.ic_plat_ndsi
    SgwStoreTab.DSI_ENHANCED -> R.drawable.ic_plat_ndsi_enhanced
    SgwStoreTab.TRANSLATIONS -> R.drawable.ic_cat_translations
    SgwStoreTab.UPDATES -> R.drawable.ic_cat_all_games
}

fun sgwRegionIconName(regionCode: String?): String {
    val key = regionCode?.trim()?.uppercase().orEmpty()
    return when {
        key.isEmpty() || key == "ALL" -> "ic_reg_all"
        key == "US" || key == "USA" || key == "U" -> "ic_reg_usa"
        key == "EU" || key == "EUR" || key == "EUROPE" || key == "E" -> "ic_reg_eur"
        key == "JP" || key == "JPN" || key == "JAPAN" || key == "J" -> "ic_reg_jpn"
        key == "WW" || key == "WORLD" || key == "W" || key == "WLD" -> "ic_reg_ww"
        key == "BR" || key == "BRA" || key == "BRAZIL" -> "ic_reg_bra"
        key == "KR" || key == "KOR" || key == "KOREA" -> "ic_reg_kor"
        else -> "ic_reg_ww"
    }
}

@DrawableRes
fun sgwRegionIconRes(regionCode: String?): Int = when (sgwRegionIconName(regionCode)) {
    "ic_reg_all" -> R.drawable.ic_reg_all
    "ic_reg_usa" -> R.drawable.ic_reg_usa
    "ic_reg_eur" -> R.drawable.ic_reg_eur
    "ic_reg_jpn" -> R.drawable.ic_reg_jpn
    "ic_reg_bra" -> R.drawable.ic_reg_bra
    "ic_reg_kor" -> R.drawable.ic_reg_kor
    else -> R.drawable.ic_reg_ww
}

fun sgwSourceTeamIconName(sourceOrTeam: String?): String {
    val upper = sourceOrTeam?.trim()?.uppercase().orEmpty()
    return when {
        upper.isEmpty() || upper == "ALL" -> "ic_src_all"
        upper == "STORM_TEAM" || upper == "STORM TEAM" || upper.contains("STORM") -> "ic_src_storm_team"
        upper == "TRANSLATIONS" || upper == "ПЕРЕВОДЫ" -> "ic_cat_translations"
        upper == "INSTALLED" || upper == "УСТАНОВЛЕННЫЕ" -> "ic_src_installed"
        else -> "ic_src_other_team"
    }
}

@DrawableRes
fun sgwSourceTeamIconRes(sourceOrTeam: String?): Int = when (sgwSourceTeamIconName(sourceOrTeam)) {
    "ic_src_all" -> R.drawable.ic_src_all
    "ic_src_storm_team" -> R.drawable.ic_src_storm_team
    "ic_cat_translations" -> R.drawable.ic_cat_translations
    "ic_src_installed" -> R.drawable.ic_src_installed
    else -> R.drawable.ic_src_other_team
}
