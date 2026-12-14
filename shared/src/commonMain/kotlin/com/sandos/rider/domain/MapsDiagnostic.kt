package com.sandos.rider.domain

enum class MapsEngineKind {
    GOOGLE_MAPS,
    OPEN_STREET_MAP,
    APPLE_MAPKIT,
}

data class MapsEngineStatus(
    val engine: MapsEngineKind,
    val keyLast4: String = "",
)

/**
 * Formats the read-only on-device Maps engine diagnostic line shown in Profile & Server Settings.
 * Never reveals more than the last 4 characters of a local API key.
 */
object MapsDiagnostic {

    fun fromRawKey(
        rawKey: String?,
        fallbackEngine: MapsEngineKind = MapsEngineKind.OPEN_STREET_MAP,
    ): MapsEngineStatus {
        val cleaned = rawKey?.trim().orEmpty()
        return if (cleaned.isNotEmpty()) {
            MapsEngineStatus(engine = MapsEngineKind.GOOGLE_MAPS, keyLast4 = cleaned.takeLast(4))
        } else {
            MapsEngineStatus(engine = fallbackEngine.takeIf { it != MapsEngineKind.GOOGLE_MAPS } ?: MapsEngineKind.OPEN_STREET_MAP)
        }
    }

    fun status(
        googleMapsEnabled: Boolean,
        keyLast4: String,
        fallbackEngine: MapsEngineKind = MapsEngineKind.OPEN_STREET_MAP,
    ): MapsEngineStatus =
        if (googleMapsEnabled && keyLast4.isNotBlank()) {
            MapsEngineStatus(engine = MapsEngineKind.GOOGLE_MAPS, keyLast4 = keyLast4.takeLast(4))
        } else {
            MapsEngineStatus(engine = fallbackEngine.takeIf { it != MapsEngineKind.GOOGLE_MAPS } ?: MapsEngineKind.OPEN_STREET_MAP)
        }

    fun formatLine(status: MapsEngineStatus): String = when (status.engine) {
        MapsEngineKind.GOOGLE_MAPS -> "Maps engine: Google Maps SDK (key ...${status.keyLast4.takeLast(4)})"
        MapsEngineKind.APPLE_MAPKIT -> "Maps engine: Apple MapKit fallback (no local key)"
        MapsEngineKind.OPEN_STREET_MAP -> "Maps engine: OpenStreetMap fallback (no local key)"
    }
}
