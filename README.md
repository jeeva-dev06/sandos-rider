# Sandos Rider v2.1.0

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

### Google Maps key (optional)

The app draws native Google Maps when a Maps SDK for Android key is supplied at build time. Without a key it falls back to the built-in keyless OpenStreetMap renderer, so a key is never required to build or test.

Add the key to the git-ignored root `local.properties` (or set it as an environment variable). `GOOGLE_MAPS_API_KEY` is read first, then `MAPS_API_KEY`:

```properties
GOOGLE_MAPS_API_KEY=your-android-restricted-key
```

The build injects it into the manifest (`com.google.android.geo.API_KEY`) and `BuildConfig.GOOGLE_MAPS_API_KEY`. Never commit a key. Restrict it in Google Cloud Console to the `com.sandos.rider` / `com.sandos.rider.debug` package names and your signing SHA-1.

## What's new in v2.1.0

| Feature | What the rider gets |
|---|---|
| Native Google Maps | Home, Active Delivery and the incoming-offer card use `maps-compose` with the Midnight Cockpit (dark) or Chennai Noon (light) style. The map shows the store Ember hub, customer drop pins, the live rider puck, auto-fit bounds and a 1-tap Recenter. The 136 dp offer map is lite mode with every gesture off. Without a key, the keyless OpenStreetMap renderer is used. |
| Backend road routes | Route polylines come from sandos-backend `POST /api/v1/maps/route`, the cached Google Routes proxy (Google polyline, precision 1e5). They fall back to OSRM, then to a direct dashed line when offline. `0,0`, NaN and out-of-range points are never sent; the map falls back to Thoraipakkam (12.9416, 80.2362). |
| Razorpay doorstep UPI | Choosing **Doorstep UPI** on a COD order fetches a dynamic Razorpay QR: a hosted image via Coil, or a QR drawn locally from `upi_uri`. The sheet shows the exact ₹ amount and a Test Mode pill in Razorpay test mode. The app polls the payment status every 4 s while the sheet is visible. On `PAID` it shows **✓ UPI Payment Received**, turns the order prepaid, and completes it as `PREPAID` with `collected_amount = 0`; the backend refuses `COD_UPI` for paid orders. |
| Branch UPI fallback | When the backend offers only the branch UPI (`branch_upi` / `MANUAL_CONFIRM`), or cannot be reached, the app shows the QR with **Manual UPI check required**. The rider confirms the payment as `COD_UPI`, or switches to Cash, without waiting for a webhook. Cash can be selected at any time, and doing so stops polling. |

## What's new in v1.1 (rider-first)

| Feature | What the rider gets |
|---|---|
| **Transparent upfront payout** | Every offer shows base + distance + rain/peak + tip = **guaranteed** total before accepting |
| **2-order corridor batching** | Two same-corridor orders in colour-coded **ORANGE / TEAL** bags; wrong-bag pickup is blocked, drops follow sequence (re-orderable) |
| **Live KDS wait-pay** | Counter clock starts on "Reached counter"; **₹2/min after 7 min**, frozen at pickup and paid with the trip |
| **Bike breakdown bag relay** | Nearby relay rider assigned, 4-digit handover code, COD liability locked on handover |
| **Customer-unreachable protocol** | 2 logged calls + ping + gate photo with GPS + 5-minute timer → penalty-free close with an immutable audit (queued offline) |
| **COD change helper** | Tap the note handed over (₹200/₹500/₹1000/₹2000 or custom) → exact change and note breakdown |
| **Net-profit math** | Gross − km × fuel rate (editable, default ₹2.5/km) = net take-home, today and week, plus ₹/hr |
| **Helmet voice cues** | Tamil/English TTS for new offer, batch, order ready, wait-pay, arrival, COD amount, delivered, break ending, relay code |
| **Rain / Glove mode** | Larger targets and a screen lock that needs a deliberate **1.2 s hold** to unlock |
| **Monthly earnings PDF** | Earnings & attendance statement, shared via a non-exported FileProvider scoped to `cache/statements/` |
| **Gate Notes** | Verified gate pin + tags (back gate, security ID, keycard lift, call at gate) per building, e.g. Tidel Park, OMR Tech Park |
| **1-tap escalation + Smart SOS** | Live alert to the branch shift lead with acknowledgement; SOS shares live location |
| **Shift controls** | 15-minute streak-protected break (3/day), Heading Home filter, Return-to-Kitchen pulse when idle |

---

## Demo Mode (no backend needed)

On the login screen, tap **Try Demo Mode**. The app switches to an in-memory sandbox set in Chennai (Thoraipakkam / OMR) and runs a full delivery loop in about 60 seconds:

1. **Go Online** on Home. The radar animation runs, and an **incoming offer** appears with a 30 s radial countdown (`2.4 km · COD ₹415`).
2. **Swipe to accept.** The kitchen status updates live from the KDS feed: `Grilling · Ready in 1 min` → `Packing` → **READY AT COUNTER**.
3. Slide **Reached counter**. Run the **bag check**: tick every item, including the emerald **FREE OFFER** Passion Fruit Mojito, and note the **NO CUTLERY** and **FRAGILE DRINK** warnings.
4. Slide **Picked up**. Use **Navigate** (Google Maps), **Call customer**, or the Tamil/English quick-chat chips.
5. Slide **Arrived**, then **Complete delivery**. Enter PIN **`4829`** on the glove-size keypad. Collect cash, or switch to **Doorstep UPI** and show the QR.
6. The **Cash Vault** adds the COD entry, **Earnings** adds one trip, and the next offer arrives. A third order pushes cash in hand past ₹2,000, which shows the amber settlement alert.

**v1.1 corridor walkthrough.** In the app, the first demo offer is now a **2-order OMR corridor batch** (#1042 ORANGE + #1043 TEAL, guaranteed ₹133):

1. Check the itemised payout card, then swipe to accept. The Active tab shows the batch timeline.
2. Slide **Reached counter**: the demo counter has already run 8:15, so the wait-pay ticker shows **+₹4** and keeps climbing.
3. Bag-check #1042, tap the **ORANGE** bag (TEAL is refused), and pick up. Tap stop #1043 and repeat with **TEAL**.
4. At OMR Tech Park, open **Gate Notes** (verified by 6 riders). Deliver with PIN **`4829`** and try the **change helper** with a ₹500 note.
5. At Tidel Park, tap **Customer not responding?**. Log 2 calls, send the ping and take the gate photo; the demo timer starts at 4:30, so the penalty-free close unlocks in about 30 s.
6. Back on Home: the **kitchen pulse**, **15-min break**, **Heading Home**, **Need help?** and **Smart SOS / bag relay** are all live. **Earnings** shows net profit and the monthly PDF. **Profile** has the voice-cue and Rain/Glove toggles.

You can also turn Demo Mode on or off later in **Profile**.

---

## Connecting to `sandos-backend`

| Build   | Default API URL                                                  |
|---------|------------------------------------------------------------------|
| debug   | `http://192.168.1.6:8000` (cleartext allowed only in `src/debug`) |
| release | `sandos.releaseApiUrl` in `gradle.properties` (HTTPS)            |

To change the server in a debug build: **Profile → tap the version label 5 times → Server URL**. The panel has quick chips for `192.168.1.6:8000` and for the emulator host `10.0.2.2:8000`.

### Rider API routes to verify locally (sandos-backend v4.4)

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
| POST | `/api/v1/rider/offers/{offerId}/accept-batch` | **v4.4** Accept a 2-order corridor batch → both orders |
| POST | `/api/v1/rider/orders/{id}/at-kitchen` | **v4.4** `{client_event_id, lat, lng, at}` → starts the wait-pay clock (`arrived_at_kitchen_at`) |
| GET | `/api/v1/rider/gate-notes?building_key=` | **v4.4** Verified gate notes for a building |
| POST | `/api/v1/rider/gate-notes` | **v4.4** `{building_key, building_name, actual_gate_lat, actual_gate_lng, tags, note, order_id}` |
| POST | `/api/v1/rider/orders/{id}/unreachable` | **v4.4** Immutable unreachable audit (calls, ping, gate photo + GPS, resolution) |
| POST | `/api/v1/rider/escalations` | **v4.4** `{order_id, reason, lat, lng, branch_manager_phone, client_event_id}` → ticket |
| POST | `/api/v1/rider/sos` | **v4.4** `{lat, lng, order_id, client_event_id}` |
| POST | `/api/v1/rider/orders/{id}/relay` | **v4.4** Bike breakdown → relay rider + handover code |
| GET | `/api/v1/rider/relays/{relayId}` | **v4.4** Relay status |
| POST | `/api/v1/rider/relays/{relayId}/handover` | **v4.4** `{handover_code}` → HANDED_OVER |
| POST | `/api/v1/rider/break` | **v4.4** `{reason, minutes}` → break status |
| POST | `/api/v1/rider/break/end` | **v4.4** End the break early |
| POST | `/api/v1/rider/heading-home` | **v4.4** `{enabled, area_name, home_lat, home_lng}` |
| GET | `/api/v1/rider/kitchen-pulse` | **v4.4** Grilling count + pickup chance for idle riders |
| GET | `/api/v1/rider/statements/monthly?month=YYYY-MM` | **v4.4** Monthly earnings & attendance statement |
| WS | `/ws/rider?token=<access>` | Events with a `type` field: `offer`, `offer_withdrawn`, `kitchen_status` (`PREPARING`/`PACKING`/`READY`), `order_updated`, `order_cancelled` |

### v2.1.0 maps & doorstep UPI routes

| Method | Route | Purpose |
|---|---|---|
| GET | `/api/v1/maps/config` | `{provider: google\|osrm, places_enabled, traffic_mode, daily_cap_reached}` |
| POST | `/api/v1/maps/route` | `{origin: {lat, lng}, destination: {lat, lng}}` → `{encoded_polyline (precision 1e5), distance_meters, duration_seconds, eta_minutes, provider: google\|osrm\|haversine, cached}` |
| GET | `/api/v1/payments/config` | `{razorpay_enabled, key_id, mode: test\|live}` (public key id only) |
| POST | `/api/v1/payments/razorpay/doorstep-qr` | `{order_id: int}` → `{qr_id, qr_image_url, upi_uri, amount_paise, status: CREATED\|MANUAL_CONFIRM\|UNAVAILABLE, provider: razorpay_qr\|razorpay_payment_link\|branch_upi\|none}` |
| GET | `/api/v1/payments/razorpay/status/{order_id}` | `{payment_status, is_paid, payment_method, amount_due_paise, cod_amount_due, razorpay_payment_id, refund_due}` |

**Completion rule:** after a Razorpay doorstep payment settles, the backend treats the order as prepaid. The app then sends `payment_collected_mode = PREPAID` with `collected_amount = 0`. Manual branch-UPI and cash collections send `COD_UPI` / `COD_CASH` with the exact whole-rupee due. If the backend answers "already paid" to a cash completion, the app checks Razorpay again, settles the order as prepaid and keeps the PIN, so one more tap completes it.

**v4.4 additive fields:** orders may carry `arrived_at_kitchen_at`, `batch_id`, `bag_color`, `building_key` and `payout_breakdown`; offers may carry `payout_breakdown` and a `batch` of slots; earnings add `km_ridden_today/week`, `online_minutes_today/week` and `today_wait_pay`; deliver accepts `wait_pay`. Older backends that omit them still work.

**Idempotency:** `client_event_id` on pickup, arrived, deliver and the unreachable audit must be treated as an idempotency key. If a request repeats an already-applied event, the backend should return `2xx` or `409`. The offline queue replays these events after the rider regains signal.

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
│   │              TransparentPayoutCard · BatchedDeliveryTimelineCard · ChangeHelperBar · UnreachableProtocolSheet
│   │              GateNotesSheet · ManagerEscalationSheet · BreakdownRelaySheet · ShiftControlsPanel
│   │              ReturnToKitchenPulseCard · NetProfitEarningsCard · RainGloveOverlay
│   └── theme/     Color · Type · Theme (Obsidian / Daylight tokens, tabular numerics)
├── i18n/          RiderStrings (EN + Chennai Tamil dictionary, quick-chat presets)
├── domain/        DeliveryStateMachine · CodVaultCalculator · DeliveryPinHash · UpiPayment
│                  BatchOrderCoordinator · WaitPayCalculator · RelayHandoverEngine · UnreachableProtocolStateMachine
│                  ChangeHelperCalculator · NetProfitCalculator · ShiftControlsReducer
├── audio/         VoiceCue · RiderVoiceAnnouncer (Tamil / English TextToSpeech)
├── pdf/           MonthlyEarningsPdfGenerator (statement PDF → FileProvider)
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

204 JVM unit tests cover backend route decoding (precision 5) with the OSRM and direct fallbacks, safe coordinate guarding, Razorpay doorstep UPI (QR fetch, local fallback URI, live `PAID` → `PREPAID` completion, the branch-UPI manual path, polling that stops on cash or when the sheet closes), corridor batching, wait-pay, relay handover, the unreachable protocol, change and net-profit math, shift controls, voice-cue text, statement PDF content, an end-to-end v1.1 corridor demo loop, the state machine, the COD vault math, the adaptive location policy, the offline queue (persistence, ordering, idempotent retry), EN/Tamil string parity, and view-model duty, dispatch and earnings transitions.

## Licences

Plus Jakarta Sans is used under the SIL Open Font License 1.1 (see `third_party/fonts/PlusJakartaSans-OFL.txt`).
