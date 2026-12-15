package com.sandos.rider

/**
 * The white-label brand in one place. Every value here is today's default; a client rebrand changes this file
 * (plus the icons and splash listed in docs/CLIENT_ASSET_SWAP.md) and nothing else in `:shared`.
 *
 * Runtime values the server sends (branch name, UPI handle, manager phone) always win over these fallbacks.
 */
object BrandConfig {
    /** The short brand ("Sandos"), as a branch name prefix and in labels. */
    const val BRAND_NAME = "Sandos"

    /** The app's own name: login / profile version label, tracking notification, statement title and PDF name. */
    const val APP_NAME = "Sandos Rider"

    /** Branch names arrive as "Sandos Thoraipakkam"; screens with little room drop this prefix. */
    const val BRANCH_NAME_PREFIX = "$BRAND_NAME "

    /** Map pin label for the kitchen pickup point. */
    const val PICKUP_PIN_LABEL = "$BRAND_NAME Pickup"

    // ---------------------------------------------------------------- fallback kitchen
    // Used for the map camera, the dev route simulator and labels when the server has not sent a branch yet.

    const val FALLBACK_KITCHEN_NAME = "Sandos Thoraipakkam"
    const val FALLBACK_KITCHEN_AREA = "Thoraipakkam"
    const val FALLBACK_KITCHEN_LAT = 12.9416
    const val FALLBACK_KITCHEN_LNG = 80.2362

    // ---------------------------------------------------------------- payments
    // Doorstep UPI fallbacks when the branch sends no `upi_vpa` (Android overrides them from local.properties).

    const val DEFAULT_UPI_VPA = "sandos.thoraipakkam@okicici"
    const val DEFAULT_UPI_PAYEE_NAME = FALLBACK_KITCHEN_NAME

    // ---------------------------------------------------------------- support

    /** Contact in the User-Agent the app sends to the public OSRM routing server. */
    const val SUPPORT_EMAIL = "support@sandos.in"

    /** Product token of that User-Agent. */
    const val USER_AGENT_PRODUCT = "SandosRider"

    /** Dialled for SOS / breakdown help when the rider has no branch manager phone on file. */
    const val EMERGENCY_PHONE = "112"
}
