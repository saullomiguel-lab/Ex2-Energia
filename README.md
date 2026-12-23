# Energia EX2

**Open-source home dashboard, energy telemetry, trip recorder, real-range calculator, and charging/V2L controller for the Geely EX2 (Flyme Auto / Android 9 head unit).**

> **Free & Open Source** — Made for Geely EX2 owners. If anyone charged you for this app, you were scammed.  
> This is an independent community project, not affiliated with Geely.

---

## Download Latest APK

- **Car APK (`carRelease`, signed with AOSP `test-keys`, isolated UID):** [`releases/Ex2-Energia-v1.2.0-car.apk`](releases/Ex2-Energia-v1.2.0-car.apk) *(v1.2.0 — Android 9 / API 28, single `classes.dex`, ~5.9 MB)*
- **In-App Updates:** Energia EX2 checks GitHub Releases automatically and offers 1-tap download & installation directly on the head unit.

---

## Screenshots (Real Geely EX2 Head Unit)

### Home Dashboard — 3 Configurable Layouts (Light & Dark Themes)

| Wide Right Stage — Light (`Layout C`) | Wide Right Stage — Dark (`Layout C`) |
| :---: | :---: |
| ![Dash Wide Light](docs/screenshots/01_dash_wide_light.png) | ![Dash Wide Dark](docs/screenshots/02_dash_wide_dark.png) |

| 3 Columns Cockpit — Dark (`Layout B`) | 4 Tiles Clean — Light (`Layout A`) |
| :---: | :---: |
| ![Dash 3 Columns Dark](docs/screenshots/03_dash_3col_dark.png) | ![Dash 4 Tiles Light](docs/screenshots/04_dash_4tiles_light.png) |

### Settings, Languages & Trim/Color Selector

![Dash Settings](docs/screenshots/05_dash_settings.png)

### Energia EX2 Telemetry Suite

| Trip Statistics & Consumption Curve | Energy Monitor (CAN 1 Hz) |
| :---: | :---: |
| ![Trip Statistics](docs/screenshots/06_trips.png) | ![Energy Monitor](docs/screenshots/07_energy_monitor.png) |

| Usage Calendar & Monthly Projections | Real Range Calculator & Cluster Converter |
| :---: | :---: |
| ![Usage Calendar](docs/screenshots/08_calendar.png) | ![Real Range Calculator](docs/screenshots/09_real_range.png) |

| Charging Limits, V2L & Super Eco | Charge History & FIFO Battery Slices |
| :---: | :---: |
| ![Charging & V2L](docs/screenshots/10_charging_v2l.png) | ![Charge History](docs/screenshots/11_charge_history.png) |

### About & Credits

![About Screen](docs/screenshots/12_about.png)

---

## Features

### 1. Modular Drag-and-Drop Home Dashboard (Optional Launcher)
- **Visual Modular Layout Builder (`Settings → Edit layout`):**
  - **6 Structural Skeletons:** 3 Classic layouts (**A** `4 Blocks`, **B** `3 Columns`, **C** `Wide Stage`) + 3 Native Embedded CarPlay / Android Auto layouts (**D** `Cockpit CP`, **E** `CP + 3 Cards`, **F** `CP Max`).
  - **10 Draggable Modules:** *Climate / Live Charge, Media & Apps, Drive / Regen / 12V / Volume, Vehicle Shortcuts, Weather & GPS, Road Incline & GPS Compass, Battery Cost Slices, Recent Consumption, Charge History, Usage Calendar*.
  - **Full Repositioning:** Drag individual modules into any slot, stack multiple swipeable pages inside the same slot, swap whole multi-page cards by dragging their `⠿` header, and freely drag the **EX2 Vehicle** and **CarPlay / Android Auto** cards (or use `⇄ Sides` / `⇅ Top/Bottom`) to flip Left ↔ Right or Top ↔ Bottom. Editing completes once all slots are filled.
  - **Constraint-Driven Adaptive Cards (`BoxWithConstraints`):** Every module inspects its exact width & height in `dp` and restructures cleanly without clipped text — including horizontal 3-card strips on wide-short slots and a **Weekly Strip Calendar** with `< Month >` navigation on compact slots.
- **Native Embedded Apple CarPlay & Android Auto (15:7 · 60 FPS):**
  - Layouts `D`, `E`, and `F` embed the live CarPlay / Android Auto projection directly inside the dashboard via `TextureView` + native `IExFeatureManager` Binder bridge (`1920×896` exact `15:7` aspect ratio, synchronous touch forwarding, zero-reconnect `movableContentOf` switching, and 1-tap `⤢ Fullscreen` toggle).
  - When disconnected, shows a clean "Awaiting connection" card with Weather, Battery Value, Cost/km, and direct launch buttons.
- **Clean Mode (Eye Toggle — Zero Visual Clutter):**
  - Available on every layout: collapses secondary cards into calm monochrome glance tiles while preserving **Gear, Speed, Panel Range, Real Range (City & Highway), and Battery Bar** on the main vehicle card. Tap any collapsed card to reveal it temporarily for a configurable duration (`5s / 8s / 12s / 15s`).
- **Native Bars Preserved:** Optional `.Home` launcher alias replaces only the home canvas while keeping Flyme Auto's native top status bar (`72 px`) and bottom dock (`112 px`) intact.
- **Trim & Color Photorealistic Car Visuals:** Supports both **EX2 Pro** and **EX2 Max** across all 4 factory colors (*Green, White, Silver, Gray*), plus quick buttons for **Frunk**, **Trunk**, and **Door Open** status.
- **Smart Climate Control (HVAC):** Translucent cabin view, split **Cold (`17–24°C`, 8 steps)** and **Hot (`25–32°C`, 8 steps)** selector, 8-step fan speed, native Geely button layout (*Face, Feet, Windshield, Recirculation, Power, A/C, Front/Rear Defrost, Quick Cool, Quick Heat*), and 1-tap jump to the native Climate app.
- **Automatic Live Charging View:** When the charger is plugged in, the Climate slot automatically transforms into a live AC/DC charging dashboard with power curve (`start% → 100%`), live cost counter, charging station selector, charge limit control, and Stop Charging button (with 1-tap toggle back to Climate).
- **Road Incline & GPS Compass:** Live CAN road slope gauge (`ESC_RoadInclnRoadIncln`) paired with GPS heading compass.
- **Media, Volume & Apps:** CarAudioManager volume control, active media session metadata & playback controls, FM Radio shortcut, and smart Apple CarPlay / Android Auto connection tile.
- **Weather & GPS:** Live city/neighborhood reverse geocoding + free [Open-Meteo](https://open-meteo.com/) forecast alongside the car's real exterior temperature sensor (`AC_AMBIENT_TEMP`).
- **Vehicle Shortcuts & Bidirectional Sync:** Drive mode (*Eco / Comfort / Sport*) and Regeneration (*Low / Medium / High*) sync both actively and passively with external car changes; 12V auxiliary battery monitor, Windows open/close, Camera 360°, Auto Hold, AEB, HDC, ESC, Wireless Charger, Screen Off (true hardware backlight toggle), and optional **Auto-Restore on Ignition**.
- **Built-in GitHub Auto-Updater:** Checks GitHub Releases automatically, displays an update notification popup, and installs new releases directly from the About screen.

### 2. Energy & Battery Analytics
- **Real Range Calculator (`RangeModel`):** Physics-based model calibrated for the Geely EX2 (`39.4 kWh` usable LFP pack vs. `4.1 km/%` cluster rating) factoring speed, outside temperature, A/C load, passengers, luggage, terrain, rain, arrival reserve, cluster-to-real converter, and speed recommendation ("Will I make it?").
- **FIFO Charge Slices (`ChargeSlices`):** Every charging session enters the battery as a color-coded slice with its own station tariff (`R$/kWh` + activation fee). As you drive, the oldest slice is consumed first, tracking the real monetary value currently sitting inside the HV battery and exact real cost per km.
- **Automatic Trip & Charge Recorder (`RecorderService`):** Runs as a foreground service (`START_STICKY`) with `BOOT_COMPLETED` startup, recording trips, 10-second charging power samples, hard acceleration/braking scores, regenerative braking km/cost savings, and daily usage calendar into local SQLite (`energia_ex2.db`).
- **10-Language Auto-Translating UI (`I18n`):** Automatically follows the Geely EX2 head unit's system language (with optional manual override in Settings):
  - `pt` Português · `en` English · `es` Español · `fr` Français · `ru` Русский · `ar` العربية · `th` ภาษาไทย · `vi` Tiếng Việt · `id` Bahasa Indonesia · `zh` 中文

---

## How It Works — Architecture & Source Map

```text
app/src/
├── car/AndroidManifest.xml          # Car flavor manifest (isolated UID; signed with AOSP platform key)
└── main/
    ├── AndroidManifest.xml          # Permissions, MainActivity, optional .Home alias, RecorderService, BootReceiver
    ├── assets/
    │   ├── roadcastd                # ARM64 CAN bus daemon pushed & supervised on /data/local/tmp/roadcastd
    │   └── i18n/{en,es,fr,ru,ar,th,vi,id,zh}.json   # 990+ key localization tables across 10 languages
    ├── res/
    │   ├── font/geely_bold.ttf      # Geely headline/numeric typeface + Inter secondary UI font
    │   └── drawable-nodpi/          # EX2 Pro/Max trim & color renders + cabin HVAC backdrops
    └── kotlin/com/energiaex2/app/
        ├── MainActivity.kt          # 1280dp proportional scaling (1.5x on 1920x1080), theme & live I18n sync
        ├── car/
        │   ├── VehicleProps.kt      # All VHAL property IDs, area masks & command enums
        │   ├── CarReader.kt         # CarPropertyManager + ICarProperty fallback + ECARX logical wrapper
        │   ├── CarRepository.kt     # 1 Hz polling loop, optimistic UI holds, auto-restore on ignition
        │   ├── CarState.kt          # Immutable vehicle telemetry snapshot
        │   ├── RoadcastManager.kt   # Pure-Kotlin @roadcast v3 socket client + 1 Hz CAN signal decoder
        │   ├── LocalAdbShell.kt     # Minimal pure-Kotlin ADB client talking to 127.0.0.1:5555
        │   ├── DashSystemController.kt # CarAudioManager, MediaSession, app intents, .Home alias, backlight sysfs
        │   ├── EmbeddedProjectionHost.kt # Native CarPlay/AA TextureView 15:7 Binder bridge & sync touch forwarding
        │   └── VhalDiscovery.kt     # Built-in hidden diagnostic VHAL property scanner
        ├── data/
        │   ├── Db.kt                # SQLite schema (trips, charges, charge_samples, stations, settings)
        │   ├── Recorder.kt          # Trip/charge state machine, CAN energy integration, auto charge-limit stop
        │   ├── RecorderService.kt   # Foreground service + BootReceiver
        │   ├── ChargeSlices.kt      # FIFO battery energy cost accounting engine
        │   ├── WeatherLocationManager.kt # GPS/Network + Open-Meteo + BigDataCloud reverse geocoding + GPS compass
        │   ├── AppUpdater.kt        # GitHub Releases checker, APK downloader & PackageInstaller/ADB updater
        │   ├── DiagLogger.kt        # Deduplicated rotating diagnostic JSONL logger
        │   ├── FieldTracker.kt      # Signal health & mapping verifier
        │   └── UsbBackup.kt         # Export logs + energia_ex2.db to USB flash drive or Downloads
        ├── model/
        │   └── RangeModel.kt        # Physics-based EV consumption & arrival SOC predictor
        └── ui/
            ├── App.kt               # 3-column shell, navigation, update popup & live range header
            ├── I18n.kt              # Zero-bloat exact + regex template translation engine
            ├── Kit.kt               # Shared UI components, custom Compose LineChart & 3D cylinder Wheel picker
            ├── Theme.kt             # Light & Dark color palettes
            ├── Tips.kt              # Contextual info tooltips
            └── screens/
                ├── DashScreen.kt    # Modular 6-skeleton Home Dash, adaptive SlotMetrics cards, Clean Mode & HVAC
                ├── DashLayoutConfig.kt # 10-module catalog, 6 skeletons & JSON persistence (with flip/mirror flags)
                ├── DashLayoutEditor.kt # Full-screen drag-and-drop visual Layout Builder
                ├── DashExtendedComponents.kt # ZenRevealCard, EmbeddedProjectionCard, Incline & Compass card
                ├── TripsScreen.kt   # Consumption curve, trip log & diagnostics
                ├── EnergyScreen.kt  # Donut breakdown, efficiency, 7-day timeline & range drop
                ├── CalendarScreen.kt# Monthly heatmap, multi-day/week Σ selector & pace forecast
                ├── CalcScreen.kt    # Interactive Real Range Calculator & Cluster Converter
                ├── ChargeScreens.kt # Charge limit, periodic 100% LFP calibration, V2L, stations & history
                ├── OtherScreens.kt  # Live Trip, Live Charge, Maintenance VHAL inspector, Updater & About screen
                └── DiagLogsScreen.kt# Hidden diagnostics & USB backup screen (5 taps on km or 3 taps on version)
```

---

## Complete Geely EX2 VHAL Property Reference

All properties are read/written via `android.car.hardware.property.CarPropertyManager` (with reflection fallback to `ICarProperty.setProperty` on Android 9 when vendor property types mismatch). Source: [`VehicleProps.kt`](app/src/main/kotlin/com/energiaex2/app/car/VehicleProps.kt) and [`CarReader.kt`](app/src/main/kotlin/com/energiaex2/app/car/CarReader.kt).

### Battery, Range & Energy Flow

| Property Name | Hex ID | Decimal ID | Type | Access | Area | Decoding / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `ED_EV_BATTERY_PERCENTAGE` | `0x2140A6ED` | `557885165` | `int` | R | `0` | Primary HV SOC `%` (divide by `10` if raw `> 100`) |
| `EV_BATTERY_LEVEL` | `0x11600309` | `291504905` | `float` | R | `0` | Fallback HV SOC `%` or `Wh` |
| `RANGE_REMAINING` | `0x11400308` | `289407752` | `int` | R | `0` | Cluster displayed range in `km` |
| `EVDT_MODE` | `0x2140A6CE` | `557885134` | `int` | R/W | `0` | Range display mode — Read: `0`/`2` = Dynamic, `1` = Standard; Write: `2` = Dynamic, `1` = Standard |
| `ED_DRIVING_ENERGY_FLOW` | `0x2160A6E9` | `559982313` | `float` | R | `0` | Energy distribution: Traction `%` |
| `ED_CLIMATE_ENERGY_FLOW` | `0x2160A6EA` | `559982314` | `float` | R | `0` | Energy distribution: Climate/HVAC `%` |
| `ED_BATTERY_ENERGY_FLOW` | `0x2160A6EB` | `559982315` | `float` | R | `0` | Energy distribution: Battery conditioning `%` |
| `ED_OTHER_ENERGY_FLOW` | `0x2160A6EC` | `559982316` | `float` | R | `0` | Energy distribution: Low-voltage / Other `%` |
| `BODY_BATTERY_U_BATT_INFO` | `0x21408006` | `557875206` | `int` | R | `0` | 12V auxiliary battery in tenths of a Volt (`137` → `13.7 V`) |

### Driving, Speed, Gear & Regeneration

| Property Name | Hex ID | Decimal ID | Type | Access | Area | Decoding / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `IPKFUEL_VEHICLE_SPEED` | `0x2140A258` | `557883992` | `int` | R | `0` | Exact cluster speed: `raw * 0.05625f` (`km/h`) |
| `PERF_VEHICLE_SPEED` | `0x11600207` | `291504647` | `float` | R | `0` | Fallback speed (`km/h`); add `+1 km/h` above `10 km/h` to match cluster |
| `PERF_ODOMETER` | `0x11600204` | `291504644` | `float` | R | `0` | Total odometer (`km`) |
| `GEAR_SELECTION` | `0x11400400` | `289408000` | `int` | R | `0` | Bitmask: `0x1`=N, `0x2`=R, `0x4`=P, `0x8`=D |
| `CURRENT_GEAR` | `0x11400401` | `289408001` | `int` | R | `0` | Fallback gear bitmask |
| `IGNITION_STATE` | `0x2140800B` | `557875211` | `int` | R | `0` | `0`=OFF, `1`=ACC, `2`=ON/READY |
| `PHEV_DRV_MODE_SET` | `0x214020D5` | `557850837` | `int` | R/W | `0` | Drive mode: `1`=Comfort, `2`=Eco, `3`=Sport |
| `IPK_AVERAGE_POWER_CONSUMPTION` | `0x2140A6AA` | `557885098` | `int` | R | `0` | Cluster average consumption: `(raw / 10f) - 20f` (`kWh/100 km`) |
| `ENERGY_REGEN_LEVEL` | `0x2140A6F3` | `557885171` | `int` | R/W | `0` | Read ECARX enums: `0`=Off, `537003265`=Low, `537003266`=Mid, `537003267`=High, `537003268`=Auto. Write: `1`=Low, `2`=Mid, `3`=High |
| `SUPER_ENERGY_SAVING_MODE_SWT` | `0x2140A6D2` | `557885138` | `int` | R/W | `0` | Super Eco mode (ECO + A/C off + 90 km/h cap): `1`=ON, `2`=OFF |

### Charging (AC / DC) & V2L Discharging

| Property Name | Hex ID | Decimal ID | Type | Access | Area | Decoding / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `CHARGING_DISCHARGING_STATE` | `0x2140737E` | `557871998` | `int` | R | `0` | Raw charging/discharging state |
| `CHARGING_PLUG_STATE` | `0x21407289` | `557871753` | `int` | R | `0` | Raw plug state |
| `LOGICAL_CHARGE_STATE` | `0x24202000` | `606100480` | `int` | R | `0` | Resolved via ECARX `VehiclePropertyWrapper` (`adapt` enums below) |
| `LOGICAL_PLUG_STATE` | `0x2412C400` | `605225472` | `int` | R | `0` | Resolved via ECARX `VehiclePropertyWrapper` (`adapt` enums below) |
| `BATTERY_CHARGING_CURRENT_POWER` | `0x24201800` | `606098432` | `float` | R | `0` | AC charging power (`kW`) |
| `DC_CHARGING_POWER` | `0x24203500` | `606105856` | `float` | R | `0` | DC fast charging power (`kW`) |
| `CHARGING_AC_POWER_RAW` | `0x2140A6B3` | `557885107` | `int/float` | R | `0` | AC power fallback (`0.1 kW/bit`) |
| `CHARGING_DC_POWER_RAW` | `0x2140A6B4` | `557885108` | `int/float` | R | `0` | DC power fallback (`kW`) |
| `CHARGING_WORK_CURRENT` | `0x2413C400` | `605291008` | `float` | R | `0` | Charging current (`A`); apply `abs()` as BMS can report negative during charge |
| `CHARGING_WORK_VOLTAGE` | `0x2413C300` | `605290752` | `float` | R | `0` | Charging voltage (`V`) |
| `DCHA_CHARGE_ACDC_CURRENT` | `0x2160B055` | `559984725` | `float` | R | `0` | AC/DC grid current fallback (`A`) |
| `DCHA_CHARGE_ACDC_VOLT` | `0x2160B056` | `559984726` | `float` | R | `0` | AC/DC grid voltage fallback (`V`) |
| `CHARGING_ESTIMATED_TIME` | `0x2413C500` | `605291264` | `float` | R | `0` | Car-estimated time remaining (`min`) |
| `CHARGING_CAP` | `0x2140A6E2` | `557885154` | `int` | R/W | `0` | Target SOC charge limit (`%`, e.g. `80..100`) |
| `CHARGING_AC_CURRENT_VAL` | `0x2140A6D8` | `557885144` | `int` | R/W | `0` | Configured AC current limit (`5..32 A`) |
| `CHARGING_AC_SWT` | `0x2140A6DF` | `557885151` | `int` | W | `0` | AC charge switch: `1`=Start, `2`=Stop |
| `CHARGING_DC_SWT` | `0x2140A6E0` | `557885152` | `int` | W | `0` | DC charge switch: `1`=Start, `2`=Stop |
| `OBC_STS_CC` | `0x2140A800` | `557885440` | `int` | R | `0` | V2L discharge cable detection: `3` = V2L cable connected |
| `DISCHARGING_SWITCH_V2L` | `0x2140A6DE` | `557885150` | `int` | R/W | `0` | Read: `16` = Actively discharging (V2L). Write: `1`=Start, `2`=Stop |
| `DISCHARGING_SOC_SET` | `0x2140A6DC` | `557885148` | `int` | R/W | `0` | V2L protection floor (`20`, `30`, `40`, `50` %) |
| `DISCHARGING_WORK_CURRENT` | `0x2140A6B9` | `557885113` | `float/int` | R | `0` | Live V2L output current (`A`) |
| `DISCHARGING_WORK_VOLTAGE` | `0x2140A6BA` | `557885114` | `float/int` | R | `0` | Live V2L output voltage (`V`) |
| `DISCHARGING_CURRENT_PWR` | `0x2140A6BB` | `557885115` | `float/int` | R | `0` | Live V2L output power (`kW`) |

**ECARX Adapted Logical Enums:**
- **Charge State (`606100480`):** `606100481`=None, `606100482`=AC Charging, `606100483`=Ended, `606100484`=Complete, `606100485`=Preheating, `606100486`=Scheduled, `606100488`=Discharging (V2L), `606100501`=DC Fast Charging, `606100517`=AC Suspended, `606100518`=DC Ended.
- **Plug State (`605225472`):** `605225490`=Unplugged, `605225491`=AC Plugged, `605225492`=DC Plugged, `605225494`=V2L Discharge Plug, `605225499`=Integrated.

### Environment & Climate (HVAC)

| Property Name | Hex ID | Decimal ID | Type | Access | Area | Decoding / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AC_AMBIENT_TEMP` | `0x2140A377` | `557884279` | `int` | R | `0` | Exterior temperature: `(raw - 80) / 2.0` (`°C`) |
| `ENV_OUTSIDE_TEMPERATURE` | `0x11600703` | `291505923` | `float` | R | `0` | Fallback exterior temperature (`°C`) |
| `AC_POWER` | `0x2140A625` | `557884965` | `int` | R/W | `0` | Read: `1`=ON, `2`=OFF. Write: `1`=Turn on/toggle (turn off by setting fan speed to `0`) |
| `HVAC_TEMPERATURE_SET_AOSP` | `0x15600503` | `358614275` | `float` | R/W | `1` | Primary AOSP temperature setpoint: `17.0..32.0°C` (`17–24` Cold, `25–32` Hot) |
| `HVAC_TEMPERATURE_ADJUST` | `0x25401036` | `624955446` | `int` | R/W | `1` | Fallback temperature steps `0..30` (`17.0..32.0°C` in `0.5°C` steps) |
| `HVAC_FAN_SPEED_ADJUST` | `0x2140101F` | `557846559` | `int` | R/W | `0` | Fan speed `0..8` (`0` turns HVAC off) |
| `HVAC_FAN_DIRECTION` | `0x21401020` | `557846560` | `int` | R/W | `0` | `0`=Face, `1`=Face+Feet, `2`=Feet, `3`=Defrost+Feet |
| `HVAC_AC_ON` | `0x21401023` | `557846563` | `int` | R/W | `0` | A/C compressor toggle (`1`=ON) |
| `HVAC_AUTO_ON` | `0x21401027` | `557846567` | `int` | R/W | `0` | AUTO climate mode (`1`=ON) |
| `HVAC_RECIRC_ON` | `0x21401026` | `557846566` | `int` | R/W | `0` (R) / `117` (W) | Read area `0`: `1`=Internal, `0`=External. Write area `117`: `1`=Toggle |
| `HVAC_DEFROSTER` | `0x23401024` | `591400996` | `int` | R/W | `2` | Area `2` (Rear defroster): Read `1`=ON, Write `1`=Toggle |
| `HVAC_MAX_AC_ON` | `0x2140102F` | `557846575` | `int` | R/W | `0` | Max Cool (`1`=ON) |

### Doors, Frunk, Trunk, Windows & Vehicle Shortcuts

| Property Name | Hex ID | Decimal ID | Type | Access | Area | Decoding / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `FRONT_TRUNK_SWT` | `0x2140B048` | `557887560` | `int` | W | `0` | Open Frunk (requires Gear `P`): write `1` |
| `BCM_HOOD_STATUS` | `0x2140801E` | `557875230` | `int` | R | `0` | Frunk status: `0`=Closed, `1`=Open |
| `DOOR_MOVE` | `0x16400B01` | `373295873` | `int` | W | `0x20000000` | Rear Trunk open/close (requires Gear `P`): write `1` |
| `BODY_DOOR_TRUNK_DOOR_POS` | `0x21402013` | `557850643` | `int` | R | `0` | Rear Trunk position (`> 0` = Open) |
| `DOOR_POS_VENDOR` | `0x264020A9` | `641736873` | `int` | R | `1, 4, 16, 64` | Cabin doors (`1`=FL, `4`=FR, `16`=RL, `64`=RR; `1`=Open) |
| `WINDOW_POS_READ` | `0x234020AB` | `591405227` | `int` | R | `16, 64, 256, 1024` | Window positions (`16`=FL, `64`=FR, `256`=RL, `1024`=RR; `0..100%`) |
| `WINDOW_POS_WRITE` | `0x13400BC0` | `322964416` | `int` | W | `16, 64, 256, 1024` | Window control (`0`=Close, `100`=Open) |
| `ADAS_ACC_AUTOBRAKE_ON` | `0x2140403A` | `557858874` | `int` | R/W | `0` | Autonomous Emergency Braking (AEB): `1`=ON, `2`=OFF |
| `ADAS_HDC_CONTROL_ON` | `0x21404000` | `557858816` | `int` | R/W | `0` | Hill Descent Control (HDC): `1`=ON, `2`=OFF |
| `DRIVE_ESC_ON` | `0x21402001` | `557850625` | `int` | R/W | `0` | Electronic Stability Control (ESC): Read `1`=ON, Write `1`=Toggle |
| `DRIVE_AUTO_HOLD` | `0x2140208B` | `557850763` | `int` | R/W | `0` | Auto Hold: Read `1`/`2`=ON; Write `1`=ON, `0`=OFF |
| `BODY_WIRELESS_CHARGING_ON` | `0x214020C7` | `557850823` | `int` | R/W | `0` (R) / `5` (W) | **Inverted polarity!** `0`=ON, `1`=OFF |
| `AVM_DISPLAY_SWITCH_FROM` | `0x2140A654` | `557885012` | `int` | W | `0` | Write `4` to open native 360° Camera view |

---

## Complete Roadcast CAN Bus Signal Reference (`@roadcast`)

For high-precision 1 Hz real-time power, voltage, current, pedal, incline, and OBC charger efficiency telemetry not exposed by VHAL, Energia EX2 bundles an ARM64 daemon (`assets/roadcastd`) supervised via a pure-Kotlin local ADB client ([`LocalAdbShell.kt`](app/src/main/kotlin/com/energiaex2/app/car/LocalAdbShell.kt) connecting to `127.0.0.1:5555`).

[`RoadcastManager.kt`](app/src/main/kotlin/com/energiaex2/app/car/RoadcastManager.kt) connects to the Linux abstract Unix domain socket **`@roadcast`** using **Binary Protocol v3 (Big-Endian, 32-byte header, Magic `0x52444354`)** without JNI or NDK:
- Handshake: `MSG_HELLO (1)` → `MSG_WELCOME (2)` → `MSG_GET_SCHEMA (12)` → `MSG_GET_SIGNAL_SNAPSHOT (14)` → `MSG_SUBSCRIBE_ALL (5)` → streaming `MSG_SIGNAL_UPDATE_BATCH (16)`.

| DBC Signal Name | App Field (`RoadcastData`) | Unit / Type | Usage in Energia EX2 |
| :--- | :--- | :--- | :--- |
| `VCU_DrvPwrAct` | `motorPowerKw` | `kW` (`float`) | Real-time traction / regenerative power (negative = regenerating) |
| `TotDrvPwrAct` | `motorPowerKw` (fallback) | `kW` (`float`) | Total drive power fallback |
| `BMSH_BattVolt` | `packVoltageV` | `V` (`float`) | HV battery pack voltage |
| `BMSH_BattCurr` | `packCurrentA` | `A` (`float`) | HV battery pack current (signed: discharge vs. regen/charge) |
| `BMSH_BattSOC` | `bmsSocPct` | `%` (`float`) | High-resolution BMS state of charge |
| `VCU_AccelPedalPosition` | `accelPedalPct` | `%` (`float`) | Accelerator pedal position |
| `ESC_BrakePedalSwitchStatus` | `brakePressed` | `bool` | Brake pedal switch state |
| `ESC_RoadInclnRoadIncln` | `roadInclinePct` | `%` (`float`) | Live road gradient / incline |
| `OBC_uInAct` | `obcInVoltageV` | `V` (`float`) | On-Board Charger AC input wall voltage |
| `OBC_iInAct` | `obcInCurrentA` | `A` (`float`) | On-Board Charger AC input wall current (used to compute real OBC efficiency `battery_kW ÷ wall_kW`) |
| `VCU_ThermalPwrAct` | `thermalPowerKw` | `kW` (`float`) | Active HVAC + thermal management power draw |

---

## Flyme Auto System Intents & Hardware Paths

Used by [`DashSystemController.kt`](app/src/main/kotlin/com/energiaex2/app/car/DashSystemController.kt):

| Feature | Package / Component / Hardware Path | Notes |
| :--- | :--- | :--- |
| **Apple CarPlay** | `com.njda.adapter/.view.CarplayMainActivity` + broadcast `com.bd.systemui.cp.foreground` | Bound to `carplay.connection.service` (`com.njda.adapter.carplay.connection.IConnectionManager`, tx `3` = `isCarplayConnected()`, tx `4` = `requestCpForeground()`). Listens to `com.njda.carplay.broadcast`. Falls back to `ACTION_BLUETOOTH_SETTINGS` when disconnected |
| **Android Auto** | `com.njda.adapter/.view.AutoMainActivity` + broadcast `com.bd.systemui.aa.foreground` | Bound to `androidauto.connection.service` (`com.njda.adapter.androidauto.connection.IConnectionManager`, tx `3` = `isAndroidAutoConnected()`, tx `4` = `requestAAForeground()`). Listens to `com.njda.aauto.broadcast`. Falls back to `ACTION_BLUETOOTH_SETTINGS` when disconnected |
| **FM Radio** | `com.flyme.auto.localmusic.radio` | Native Flyme Auto radio app |
| **Geely Energy App** | `com.flyme.auto.energy` | Native vehicle energy/charging app |
| **Geely Climate App** | `com.flyme.auto.hvac/.home.HvacHomeActivity` | Native HVAC full-screen app |
| **360° Camera** | `com.ecarx.parking` + VHAL `0x2140A654 = 4` | VHAL trigger with package fallback |
| **Screen Backlight Off** | `/sys/devices/platform/11007000.i2c/i2c-0/0-002d/control_backlight_status` | Write `0` to turn off panel backlight, `1` to wake on any touch |
| **Volume Control** | `android.car.Car.AUDIO_SERVICE` (`CarAudioManager`) | `getVolumeGroupIdForUsage(1)` / `getGroupVolume` / `setGroupVolume` with `AudioManager` fallback |
| **Home Launcher Toggle** | `com.energiaex2.app.Home` (`<activity-alias>`) | Enabled/disabled at runtime via `PackageManager.setComponentEnabledSetting` |

---

## Android 9 / Flyme Auto Engineering Notes

If you fork or modify this project for the Geely EX2 (`IHU629G`, Android 9 / API 28), keep these critical constraints in mind:

1. **Platform Signing (`test-keys`, Isolated UID):** The EX2 head unit runs AOSP `test-keys`. Signing the `car` flavor with [`keys/platform.jks`](keys/platform.jks) (`android` / `platform`) grants full `signature|privileged` VHAL and system Binder permissions via a normal `/data/app` install **without** requiring `sharedUserId="android.uid.system"`. *(Note: Users upgrading from v1.0.x `android.uid.system` installs should back up `energia_ex2.db` before reinstalling under the isolated UID.)*
2. **Single `classes.dex`:** Always build `carRelease` with `isMinifyEnabled = true` and `isShrinkResources = true` so R8 produces a single `classes.dex` (`~2.5 MB`).
3. **Never Register `MY_PACKAGE_REPLACED`:** On Android 9 with system installers that run `dex2oat` (`compiler-filter=speed`) immediately after updating, launching the app on `MY_PACKAGE_REPLACED` causes concurrent `dex2oat` contention on `base.odex` (`SIGBUS`). Only register `BOOT_COMPLETED`.
4. **Disable `ProfileInstaller`:** `androidx.profileinstaller` is explicitly removed in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) because SELinux blocks `flock` for `system_app` ART profile writes on Android 9.
5. **60 FPS Compose via ART AOT (`speed`):** Installing via `adb install -r` leaves Jetpack Compose in `speed-profile` (interpreted). Always run:
   ```bash
   adb shell cmd package compile -m speed -f com.energiaex2.app
   ```
   On the EX2 hardware, this reduces `HorizontalPager` swipe frame latency from `~250 ms` down to **`17 ms` p50 / `0` missed Vsyncs**.
6. **Never Uninstall Before Updating:** Always use `adb install -r` so the SQLite database (`/data/data/com.energiaex2.app/databases/energia_ex2.db`) with all trips, charges, and station tariffs is preserved.

---

## Building & Installing from Source

### Prerequisites
- JDK 17 (e.g. Android Studio's JBR)
- Android SDK (API 28–36) configured in `local.properties` (`sdk.dir=...`)
- Gradle 9.x (or wrapper)

### Build the Car Release APK
```bash
./gradlew assembleCarRelease
```
Output APK: `app/build/outputs/apk/car/release/app-car-release.apk`

### Build the Emulator Demo APK (no car required)
```bash
./gradlew assembleEmuDebug
```

### Install on the Geely EX2 via ADB
- **macOS / Linux:**
  ```bash
  ./install_on_car.sh 192.168.1.157:5555
  ```
- **Windows (PowerShell):**
  ```powershell
  .\instalar_no_carro.ps1 -Serial 192.168.1.157:5555
  ```

---

## Credits, Development & Support

- **Base Project & Acknowledgements:** Special thanks to **Timóteo** for the base project that made this application possible:  
  **[https://github.com/Timoteohss/geelybattery_releases](https://github.com/Timoteohss/geelybattery_releases)**
- **How It Was Built:** Developed with **Antigravity, using Gemini Neon**.  
  *"Remember: AI is a tool, like a drill. Without you, it doesn't drill any wall."*
- **Developer:** **Saullo Miguel**
- **Contact / Bug Reports / Coffee (Pix):** `saullomigueldev@gmail.com`
- **License:** [Apache License 2.0](LICENSE)
