package io.github.qilaiwing.eta.agent.virtualdisplay

/** 虚拟屏运行时在系统层的呈现方式；默认推荐流体云（Live Update）。 */
internal enum class VirtualDisplayPresentationMode(val wireValue: String) {
    FLUID_CLOUD("fluid_cloud"),
    FLOATING_OVERLAY("floating_overlay");

    companion object {
        val DEFAULT = FLUID_CLOUD

        fun fromWireValue(raw: String?): VirtualDisplayPresentationMode = when (raw?.trim()?.lowercase()) {
            FLOATING_OVERLAY.wireValue -> FLOATING_OVERLAY
            FLUID_CLOUD.wireValue -> FLUID_CLOUD
            else -> DEFAULT
        }
    }
}
