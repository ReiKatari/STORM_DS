package me.magnum.melonds.domain.model

sealed class RomModFilter {
    object NONE : RomModFilter()
    object ANY_MOD : RomModFilter()
    data class SPECIFIC(val tag: String) : RomModFilter()
}

data class RomModFilterOption(
    val tag: String,
    val count: Int,
)
