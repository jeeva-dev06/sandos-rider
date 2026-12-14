#if canImport(GoogleMaps)
import GoogleMaps
#endif
import SandosRiderShared
import SwiftUI

@main
struct SandosRiderApp: App {

    init() {
        let key = Self.googleMapsApiKey()
        #if canImport(GoogleMaps)
        // Google Maps SDK is linked only when the project is generated with SANDOS_ENABLE_GOOGLE_MAPS=YES.
        if !key.isEmpty {
            GMSServices.provideAPIKey(key)
            IosMapRegistry.shared.googleMapFactory = IosGoogleMapFactory()
        }
        #else
        // Without the Google Maps SDK the shared module renders with Apple MapKit.
        _ = key
        #endif
    }

    var body: some Scene {
        WindowGroup {
            ContentView(
                versionName: Self.infoValue("CFBundleShortVersionString", fallback: "2.2.0"),
                defaultApiUrl: Self.defaultApiUrl(),
                googleMapsApiKey: Self.googleMapsApiKey()
            )
            .ignoresSafeArea(.all)
        }
    }

    private static func infoValue(_ key: String, fallback: String) -> String {
        let raw = (Bundle.main.object(forInfoDictionaryKey: key) as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if raw.isEmpty || raw.contains("$(") {
            return fallback
        }
        return raw
    }

    private static func googleMapsApiKey() -> String {
        let raw = (Bundle.main.object(forInfoDictionaryKey: "GOOGLE_MAPS_API_KEY") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if raw.isEmpty || raw.contains("$(") {
            return ""
        }
        return raw
    }

    private static func defaultApiUrl() -> String {
        let raw = infoValue("SANDOS_DEFAULT_API_URL", fallback: "https://sandos-backend.onrender.com")
        return raw.hasPrefix("http") ? raw : "https://sandos-backend.onrender.com"
    }
}
