package me.magnum.melonds.ui.common.componentbuilders

import android.content.Context
import me.magnum.melonds.ui.common.LayoutComponentViewBuilder
import me.magnum.melonds.ui.emulator.input.view.RightStickView

class RightStickLayoutComponentViewBuilder : LayoutComponentViewBuilder() {
    override fun build(context: Context) = RightStickView(context)
    override fun getAspectRatio() = 1f
}
