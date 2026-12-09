package autojs6.mobile.studio.ui.state

/** 一次性副作用：由 Activity 消费（启动系统授权/选择器）。不进入 UiState。 */
sealed interface StudioEffect {
    data object RequestScreenCapture : StudioEffect
    data object PickSafFolder : StudioEffect
    data object OpenAccessibilitySettings : StudioEffect
    data object OpenOverlaySettings : StudioEffect
}
