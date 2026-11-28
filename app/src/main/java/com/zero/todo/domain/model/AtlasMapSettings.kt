package com.zero.todo.domain.model

enum class AtlasMapProvider { GOOGLE_MAPS, MAPBOX }

enum class AtlasMapStyle { STANDARD, SATELLITE }

data class AtlasMapSettings(
    val provider: AtlasMapProvider = AtlasMapProvider.GOOGLE_MAPS,
    val mapboxStyle: AtlasMapStyle = AtlasMapStyle.STANDARD,
    val mapboxToken: String = "",
    val amapKey: String = "",
    val amapPrivacyAccepted: Boolean = false
) {
    val useMapbox: Boolean
        get() = provider == AtlasMapProvider.MAPBOX && acceptsMapboxToken(mapboxToken)

    fun effectiveAmapKey(bundledKey: String): String? =
        sequenceOf(amapKey, bundledKey).map(String::trim).firstOrNull(::acceptsAmapKey)

    companion object {
        private val publicToken = Regex("pk\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
        private val androidAmapKey = Regex("[a-fA-F0-9]{32}")

        fun acceptsMapboxToken(raw: String): Boolean = publicToken.matches(raw.trim())
        fun acceptsAmapKey(raw: String): Boolean = androidAmapKey.matches(raw.trim())
    }
}
