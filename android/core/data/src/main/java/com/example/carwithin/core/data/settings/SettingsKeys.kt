package com.example.carwithin.core.data.settings

/** All legacy preference file names and key names in one place (must stay upgrade compatible). */
object SettingsKeys {
    const val FILE_PROJECTION = "projection"
    const val FILE_NAVIGATION = "android_navigation"
    const val FILE_HOST_PREFERENCES = "MainActivity"
    const val FILE_IDENTITY = "zeeho_identity_2048"

    const val FPS = "fps"
    const val RESOLUTION_MODE = "carlife_resolution_mode"
    const val SHOW_ALL_P2P_DEVICES = "show_all_p2p_devices"
    const val VEHICLE_LABEL = "vehicle_label"
    const val TARGET_NAME_PREFIX = "target_name_"
    const val TARGET_MAC_PREFIX = "target_mac_"
    const val HOTSPOT_PREFIX = "hotspot_"
    const val HOTSPOT_PASSWORD_PREFIX = "hotspot_password_"
    const val GATEWAY_PREFIX = "gateway_"
    const val OUTPUT_AREA_PREFIX = "output_area_"

    const val FULL_AMAP = "full_amap"
    const val USER_NAME = "user_name"
    const val ONBOARDING_SEEN = "onboarding_seen"
    const val FULLSCREEN_DRAWER_HINT_SEEN = "fullscreen_drawer_hint_seen_v2"
    const val CARLIFE_HOST = "carlife_host"

    const val IDENTITY_PUBLIC = "public"
    const val IDENTITY_PRIVATE = "private"
    const val IDENTITY_PHONE_ID = "phone_id"

    fun targetName(specId: String) = TARGET_NAME_PREFIX + specId
    fun targetMac(specId: String) = TARGET_MAC_PREFIX + specId
    fun hotspot(specId: String) = HOTSPOT_PREFIX + specId
    fun hotspotPassword(specId: String) = HOTSPOT_PASSWORD_PREFIX + specId
    fun gateway(specId: String) = GATEWAY_PREFIX + specId
    fun outputArea(specId: String) = OUTPUT_AREA_PREFIX + specId
}
