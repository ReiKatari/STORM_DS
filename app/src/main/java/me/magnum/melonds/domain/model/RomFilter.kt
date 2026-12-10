package me.magnum.melonds.domain.model

enum class RomFilter(val linkedGroup: String? = null) {
    ALL,
    FAVORITES,
    RECENTLY_PLAYED,
    UNPLAYED,
    HAS_SAVES,
    DS_ONLY("nds_family"),
    DSI_ENHANCED_ONLY("dsi_enhanced"),
    DSI("dsi_family"),
    DSIWARE("dsi_family"),
    WITH_RETRO_ACHIEVEMENTS;
}
