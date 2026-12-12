# Sandos Rider v1.0

Native Android delivery-partner app for Sandos (`com.sandos.rider`), written in Kotlin with Jetpack Compose and Material 3.
It is built for riders on the road: glove-friendly swipe controls, a bilingual `EN | த` UI, offline-safe delivery steps, and a COD cash vault.

- **Pure native:** Kotlin, Jetpack Compose, Material 3. No cross-platform runtime and no NDK.
- **Toolchain:** AGP 8.7.2, Gradle 8.11.1 (wrapper), Kotlin 2.0.21, compileSdk/targetSdk 35, minSdk 26, JDK 17+.
- **Design:** Warm Obsidian dark mode (default), High-Contrast Daylight mode, Ember Orange `#E8501A`, Plus Jakarta Sans with tabular figures (`tnum`) on all money, timers, distances and PINs.

---

## Run it on your laptop (Windows)

```powershell
git clone <this-repo-url> C:\dev\SandosRider
cd C:\dev\SandosRider
```

1. Open `C:\dev\SandosRider` in Android Studio (Ladybug 2024.2 or newer). Android Studio creates `local.properties` with your SDK path; that file is git-ignored.
2. Let Gradle sync, choose a device or emulator, and press **▶ Run**.
3. Command line (from the project root):

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

The debug APK is written to `app\build\outputs\apk\debug\app-debug.apk`. Install it with:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

---

## Demo Mode (no backend needed)

On the login screen, tap **Try Demo Mode**. The app switches to an in-memory sandbox set in Chennai (Thoraipakkam / OMR) and runs a full delivery loop in about 60 seconds:

1. **Go Online** on Home. The radar animation runs, and an **incoming offer** appears with a 30 s radial countdown (`2.4 km · COD ₹415`).
2. **Swipe to accept.** The kitchen status updates live from the KDS feed: `Grilling · Ready in 1 min` → `Packing` → **READY AT COUNTER**.
3. Slide **Reached counter**. Run the **bag check**: tick every item, including the emerald **FREE OFFER** Passion Fruit Mojito, and note the **NO CUTLERY** and **FRAGILE DRINK** warnings.
4. Slide **Picked up**. Use **Navigate** (Google Maps), **Call customer**, or the Tamil/English quick-chat chips.
5. Slide **Arrived**, then **Complete delivery**. Enter PIN **`4829`** on the glove-size keypad. Collect cash, or switch to **Doorstep UPI** and show the QR.
6. The **Cash Vault** adds the COD entry, **Earnings** adds one trip, and the next offer arrives. A third order pushes cash in hand past ₹2,000, which shows the amber settlement alert.

You can also turn Demo Mode on or off later in **Profile**.

---

## Connecting to `sandos-backend`

| Build   | Default API URL                                                  |
|---------|------------------------------------------------------------------|
| debug   | `http://192.168.1.6:8000` (cleartext allowed only in `src/debug`) |
| release | `sandos.releaseApiUrl` in `gradle.properties` (HTTPS)            |

To change the server in a debug build: **Profile → tap the version label 5 times → Server URL**. The panel has quick chips for `192.168.1.6:8000` and for the emulator host `10.0.2.2:8000`.

### Rider API routes to verify locally (sandos-backend v4.x)

All JSON is snake_case. Money is whole rupees and timestamps are epoch milliseconds. Bearer auth is used everywhere except `/auth/*`.

| Method | Route | Purpose |
|---|---|---|
| POST | `/api/v1/rider/auth/otp/request` | `{phone}` → send OTP |
| POST | `/api/v1/rider/auth/otp/verify` | `{phone, otp}` → `{tokens, rider}` |
| POST | `/api/v1/rider/auth/login` | Staff `{staff_code, pin}` → `{tokens, rider}` |
| POST | `/api/v1/rider/auth/refresh` | `{refresh_token}` → tokens (used automatically on a 401) |
| GET | `/api/v1/rider/me` | Rider profile and branch |
| POST | `/api/v1/rider/duty` | `{online, branch_id}` |
| GET | `/api/v1/rider/orders/active` | Assigned / in-progress orders |
| GET | `/api/v1/rider/orders/available` | Open dispatch offers |
| POST | `/api/v1/rider/orders/{id}/accept` | Accept an offer |
| POST | `/api/v1/rider/orders/{id}/reject` | `{reason}` |
| POST | `/api/v1/rider/orders/{id}/pickup` | `{bag_check_verified, client_event_id, lat, lng, at}` |
| POST | `/api/v1/rider/orders/{id}/arrived` | `{client_event_id, lat, lng, at}` |
| POST | `/api/v1/rider/orders/{id}/deliver` | `{delivery_pin, proof_photo_uri, payment_collected_mode: COD_CASH\|COD_UPI\|PREPAID, collected_amount, client_event_id, lat, lng, at}` |
| POST | `/api/v1/rider/orders/{id}/message` | Quick-chat preset to the customer |
| POST | `/api/v1/rider/location` | `{lat, lng, bearing, speed, accuracy, battery_pct, order_id, at}` |
| GET | `/api/v1/rider/cash-shift` | COD cash in hand, ledger, settlement code |
| GET | `/api/v1/rider/earnings` | Today and week totals, breakdown, streak, trips |
| WS | `/ws/rider?token=<access>` | Events with a `type` field: `offer`, `offer_withdrawn`, `kitchen_status` (`PREPARING`/`PACKING`/`READY`), `order_updated`, `order_cancelled` |

**Idempotency:** `client_event_id` on pickup, arrived and deliver must be treated as an idempotency key. If a request repeats an already-applied event, the backend should return `2xx` or `409`. The offline queue replays these events after the rider regains signal.

**Offline PIN check:** if an order includes `delivery_pin_sha256 = sha256("<order_id>:<pin>")`, the app can verify the PIN with no signal (for example, in a basement).

---

## Screens

| Tab / surface | What it does |
|---|---|
| **Login** | Rider phone + OTP or staff code + PIN, instant `EN \| த` toggle, **Try Demo Mode** |
| **Home** | Branch badge, big Online/Offline pill, `EN \| த`, SOS. Today's trips, earnings and COD held; on-time streak; live KDS order cards; radar idle state |
| **Incoming offer** | Full-screen 30 s radial countdown, payout and distance pill, route strip, swipe to accept, decline with a reason |
| **Active** | Pickup → En Route → At Door → Done stepper, customer and landmark callout, delivery preferences, COD amber banner or PREPAID pill, bag checklist, Navigate / Call / quick chat, bottom swipe bar |
| **PIN sheet** | Four large PIN boxes, 64 dp glove keypad, Cash / Doorstep UPI QR switch, contactless photo fallback |
| **Cash Vault** | Cash-in-hand hero with ₹2,000 limit meter, per-order ledger with Cash↔UPI flip, Doorstep UPI QR, branch cashier settlement code + QR |
| **Earnings** | Today / week totals, Canvas bar chart, pay breakdown (base, distance, peak, rain, tips, incentives), streak bonus, trip history |
| **Profile** | Rider and vehicle card, Obsidian/Daylight switch, language, branch manager SOS, permission and battery health, Demo Mode, developer Server URL (debug only) |

## Architecture

```
app/src/main/java/com/sandos/rider/
├── MainActivity.kt · SandosRiderApp.kt · di/AppContainer.kt
├── ui/            RiderRoot (shell, nav, permissions) · RiderViewModel · RiderContract (state + actions)
│   ├── screens/   Login · Home · ActiveDelivery · PinDeliverySheet · CashVault · Earnings · Profile
│   ├── components/ SlideToConfirmBar · IncomingOrderOfferSheet · BagChecklistCard · RiderQuickCommBar · QrCodeImage
│   └── theme/     Color · Type · Theme (Obsidian / Daylight tokens, tabular numerics)
├── i18n/          RiderStrings (EN + Chennai Tamil dictionary, quick-chat presets)
├── domain/        DeliveryStateMachine · CodVaultCalculator · DeliveryPinHash · UpiPayment
├── data/api/      RiderModels · RiderApi · RiderRepository · RemoteRiderRepository · RiderNetwork · RiderSocket · DemoRiderRepository
├── data/offline/  OfflineActionQueue (atomic on-disk FIFO, idempotency keys, auto flush)
├── data/prefs · data/auth · data/net   DataStore settings · EncryptedSharedPreferences tokens · connectivity
└── location/      RiderLocationService (foreground, type=location) · AdaptiveLocationPolicy
```

- **Unidirectional data flow:** screens are stateless and take `(RiderUiState, (RiderAction) -> Unit)`. `RiderViewModel` is the only place where state changes.
- **Delivery state machine:** `ASSIGNED → AT_KITCHEN → PICKED_UP → ARRIVED_AT_DROP → DELIVERED`. A delivery can't be completed until the bag check is done and a valid PIN (or a permitted contactless photo) is entered; COD orders also need cash or UPI recorded.
- **Adaptive GPS:** 5 s / 10 m during a delivery, 20 s / 30 m while idle online, and completely off when the rider is offline.
- **Offline queue:** pickup, arrived and deliver events are saved atomically with an idempotency key, GPS fix and timestamp, then flushed in FIFO order when connectivity returns.

## Tests

```powershell
.\gradlew.bat testDebugUnitTest
```

JVM unit tests cover the state machine, the COD vault math, the adaptive location policy, the offline queue (persistence, ordering, idempotent retry), EN/Tamil string parity, and view-model duty, dispatch and earnings transitions.

## Licences

Plus Jakarta Sans is used under the SIL Open Font License 1.1 (see `third_party/fonts/PlusJakartaSans-OFL.txt`).
