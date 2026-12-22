package com.example.carwithin.core.model.profile

enum class CarLifeResolutionMode(val title: String, val note: String) {
    INSTRUMENT_PROPORTIONAL("车机等比高清", "默认·按当前仪表比例放大"),
    INSTRUMENT_SMOOTH("车机等比流畅", "低延迟"),
    PHONE_PROPORTIONAL("手机等比横屏", "按手机屏幕比例自动适配"),
    HD_1080("1920×1080", "16:9 1080p"),
    HD_900("1600×900", "16:9 超清"),
    HD_720("1280×720", "16:9 偏大字"),
    SD_480("848×480", "原版小屏大字"),
}

/** Constants shared by session, media and UI. */
object ProjectionDefaults {
    const val WIDTH = 848
    const val HEIGHT = 480
    const val DEFAULT_FPS = 60
    const val DEFAULT_USER_NAME = "骑士"
    const val DEFAULT_VEHICLE_NAME = "我的爱车"
    val FRAME_RATES = listOf(20, 30, 60)
    val DEFAULT_RESOLUTION_MODE = CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL
}
