# Client asset swap (rider app)

What to change, and where, when a client signs off on their own brand for the rider app. Everything listed here is
the current Sandos default; nothing else in the app carries the brand. The backend side (shop name, UPI payee,
kitchen pin, support contacts served to the apps) is covered by `docs/CLIENT_ASSET_SWAP.md` in `sandos-backend`.

Do the swap on a branch, then run the checks at the end before merging.

## 1. Shared brand config (Android and iOS)

`shared/src/commonMain/kotlin/com/sandos/rider/BrandConfig.kt` is the single source for brand text and fallbacks
used by both apps:

| Field | Default | Used for |
| --- | --- | --- |
| `BRAND_NAME` | `Sandos` | Short brand; kitchen pin title on the iOS map. |
| `APP_NAME` | `Sandos Rider` | Version label on login and profile, the tracking notification, the monthly statement title and its PDF file name (`Sandos-Rider-Statement-…pdf`). |
| `BRANCH_NAME_PREFIX` | `Sandos ` (derived) | Dropped from branch names where space is short ("Sandos Thoraipakkam" → "Thoraipakkam"). |
| `PICKUP_PIN_LABEL` | `Sandos Pickup` (derived) | Screen-reader label of the kitchen map pin. |
| `FALLBACK_KITCHEN_NAME` | `Sandos Thoraipakkam` | Map label and simulator kitchen before the server sends a branch. |
| `FALLBACK_KITCHEN_AREA` | `Thoraipakkam` | Short branch label fallback. |
| `FALLBACK_KITCHEN_LAT` / `_LNG` | `12.9416` / `80.2362` | Map camera fallback and the dev route simulator's kitchen. |
| `DEFAULT_UPI_VPA` | `sandos.thoraipakkam@okicici` | Doorstep UPI handle when the branch sends no `upi_vpa`. |
| `DEFAULT_UPI_PAYEE_NAME` | `Sandos Thoraipakkam` | UPI payee name for that fallback. |
| `SUPPORT_EMAIL` | `support@sandos.in` | Contact in the User-Agent sent to the public OSRM routing server. |
| `USER_AGENT_PRODUCT` | `SandosRider` | Product token of that User-Agent. |
| `EMERGENCY_PHONE` | `112` | Dialled by SOS / breakdown help when the rider has no manager phone. |

Server values always win: the branch name, UPI handle and manager phone the backend sends override these fallbacks.

## 2. Android (`app/`)

| Asset | File | Notes |
| --- | --- | --- |
| Launcher icon (adaptive) | `app/src/main/res/drawable/ic_launcher_foreground.xml` | 108 dp vector; keep the artwork inside the 66 dp safe zone. |
| Launcher background colour | `app/src/main/res/values/ic_launcher_background.xml` (`ic_launcher_background`) | Currently `#FFE8501A`. |
| Themed (monochrome) icon | `app/src/main/res/drawable/ic_launcher_monochrome.xml` | Android 13+ themed icons; single colour. |
| Icon wiring | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` | Only change if the drawable names change. |
| Splash mark | `app/src/main/res/drawable/ic_splash_mark.xml` | Android 12 splash icon (`windowSplashScreenAnimatedIcon`). |
| Splash background | `app/src/main/res/values/themes.xml` → `Theme.SandosRider.Starting` (`@color/sandos_obsidian_canvas`) | Colour lives in `values/colors.xml`. |
| App name | `app/src/main/res/values/strings.xml` (`app_name`) | Launcher and system label. Keep it equal to `BrandConfig.APP_NAME`. |
| UPI fallback (build) | `app/build.gradle.kts` → `SANDOS_UPI_VPA`, `SANDOS_UPI_NAME` build fields | Injected into `PlatformConfig` at startup; keep them equal to the `BrandConfig` UPI defaults. |
| Default server | `app/build.gradle.kts` → `DEFAULT_API_URL` (release reads the release URL property) | The client's backend URL. |
| Application id | `app/build.gradle.kts` → `applicationId = "com.sandos.rider"` | Change only for a separate Play Store listing (a new id is a new app). |

## 3. iOS (`iosApp/`)

| Asset | File | Notes |
| --- | --- | --- |
| App icon | none yet | Add `iosApp/SandosRider/Assets.xcassets/AppIcon.appiconset` (one 1024×1024 PNG, no transparency) and set `ASSETCATALOG_COMPILER_APPICON_NAME: AppIcon` in `iosApp/project.yml`. |
| Launch screen | `iosApp/SandosRider/Info.plist` → `UILaunchScreen` (empty dict today) | Add `UIImageName` / `UIColorName` entries pointing at the asset catalog. |
| Display name | `iosApp/SandosRider/Info.plist` → `CFBundleDisplayName`, `CFBundleName` | Home screen label. |
| Permission texts | `iosApp/SandosRider/Info.plist` → `NSLocationWhenInUseUsageDescription` and the camera usage text | They name the app ("Sandos Rider uses …"). |
| UPI payee fallback | `iosApp/SandosRider/ContentView.swift` → `sandosUpiName:` | Keep equal to `BrandConfig.DEFAULT_UPI_PAYEE_NAME`. |
| Google map kitchen pin | `iosApp/SandosRider/IosGoogleMapFactory.swift` → `kitchenPin.title` | Only used when built with Google Maps. |
| Default server | `iosApp/Config.xcconfig` (from `Config.xcconfig.example`) → `SANDOS_DEFAULT_API_URL`; fallback in `SandosRiderApp.swift` | `Config.xcconfig` is gitignored: never commit it. |
| Bundle id | `iosApp/project.yml` → `bundleIdPrefix`, `PRODUCT_BUNDLE_IDENTIFIER` | Change only for a separate App Store listing. |

## 4. Fonts and colours

The type face (Plus Jakarta Sans) is bundled in `shared` Compose resources and in `iosApp/SandosRider/Fonts/`. Brand
colours are in `shared/src/commonMain/kotlin/com/sandos/rider/ui/theme/Color.kt` (Compose) and
`app/src/main/res/values/colors.xml` (splash and launcher only). Swap both together if the client's palette differs.

## 5. Checks after the swap

1. `./gradlew :shared:compileCommonMainKotlinMetadata :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
2. Push the branch: the `Mobile CI` workflow builds the iOS app on `macos-15` and attaches `app-debug.apk` to the run
   (Actions → the run → Artifacts) for a quick install on a phone.
3. On a device: launcher icon and themed icon, splash, app name, login version label, the tracking notification, a
   doorstep UPI QR payee name, and the monthly statement PDF name.
