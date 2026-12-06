package com.example.jackripper.settings

enum class RenderQuality(val label: String, val filterBitmap: Boolean, val maxSpriteDimension: Int) {
    LOW("LOW", false, 512),
    MEDIUM("MEDIUM", true, 1024),
    HIGH("HIGH", true, 2048)
}

enum class TargetFps(val fps: Int, val label: String) {
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS"),
    FPS_90(90, "90 FPS"),
    FPS_120(120, "120 FPS")
}

data class EngineSettings(
    val musicVolume: Float = 0.7f,
    val sfxVolume: Float = 0.85f,
    val gamepadScale: Float = 1.0f,
    val dpadOffsetX: Float = 0f,
    val dpadOffsetY: Float = 0f,
    val buttonsOffsetX: Float = 0f,
    val buttonsOffsetY: Float = 0f,
    val renderQuality: RenderQuality = RenderQuality.HIGH,
    val targetFps: TargetFps = TargetFps.FPS_60,
    val showHitboxes: Boolean = false,
    val storageTreeUri: String? = null
)
