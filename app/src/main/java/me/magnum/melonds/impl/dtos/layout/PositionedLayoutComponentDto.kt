package me.magnum.melonds.impl.dtos.layout

import com.google.gson.annotations.SerializedName
import me.magnum.melonds.domain.model.layout.PositionedLayoutComponent
import me.magnum.melonds.domain.model.layout.RightStickMode
import me.magnum.melonds.domain.model.layout.ScreenAspectRatio
import me.magnum.melonds.domain.model.layout.VirtualButtonMode
import me.magnum.melonds.utils.enumValueOfIgnoreCase

data class PositionedLayoutComponentDto(
    @SerializedName("rect")
    val rect: RectDto,
    @SerializedName("component")
    val component: String,
    @SerializedName("alpha")
    val alpha: Float? = null,
    @SerializedName("onTop")
    val onTop: Boolean? = null,
    @SerializedName("locked")
    val locked: Boolean? = null,
    @SerializedName("buttonMode")
    val buttonMode: String? = null,
    @SerializedName("screenAspectRatio")
    val screenAspectRatio: String? = null,
    @SerializedName("rightStickMode")
    val rightStickMode: String? = null,
) {

    companion object {
        fun fromModel(positionedLayoutComponent: PositionedLayoutComponent): PositionedLayoutComponentDto {
            return PositionedLayoutComponentDto(
                RectDto.fromModel(positionedLayoutComponent.rect),
                positionedLayoutComponent.component.name,
                positionedLayoutComponent.alpha,
                positionedLayoutComponent.onTop,
                positionedLayoutComponent.locked,
                positionedLayoutComponent.buttonMode.takeUnless { it == VirtualButtonMode.NORMAL }?.name,
                positionedLayoutComponent.screenAspectRatio?.name,
                positionedLayoutComponent.rightStickMode.takeUnless { it == RightStickMode.TOUCH_CAMERA }?.name,
            )
        }
    }

    fun toModel(): PositionedLayoutComponent {
        return PositionedLayoutComponent(
            rect.toModel(),
            enumValueOfIgnoreCase(component),
            alpha ?: 1f,
            onTop ?: false,
            locked ?: false,
            VirtualButtonMode.entries.firstOrNull { it.name.equals(buttonMode, ignoreCase = true) } ?: VirtualButtonMode.NORMAL,
            ScreenAspectRatio.entries.firstOrNull { it.name == screenAspectRatio },
            RightStickMode.entries.firstOrNull { it.name.equals(rightStickMode, ignoreCase = true) } ?: RightStickMode.TOUCH_CAMERA,
        )
    }
}
