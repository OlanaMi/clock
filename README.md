# Worker Clock (Android — Crisp 320×180 Pixel Art)

Turn an old Android smartphone (`Android 5.0+ / minSdk 21`) into a dedicated always-on desk clock where a crisp pixel-art worker climbs ladders and physically rebuilds glowing 7-segment bars to keep exact time.

## Architecture (Hybrid Option 3)
* **`com.workerclock.core`** *(Pure Kotlin — zero `android.*` imports)*
  * `ClockConfig` & `WallClockTime` — Supports `HH:MM` (1 worker, relaxed) and `HH:MM:SS` (2 workers) + 12h/24h formats.
  * `SevenSegment` & `JobPlanner` — Computes minimal-work bar recycling (`Move` first, then `Discard` / `Fetch`) across all digit transitions.
  * `WorkshopLayout` — Exact `320×180` virtual pixel coordinates with catwalks, vertical ladders, and shortest axis-aligned pathfinding.
  * `Choreographer` — Deterministic lookahead timeline finishing right on `:00.000` (zero drift, smooth return walk after rollover).
* **`com.workerclock.render`** *(Pure Kotlin — swappable animation layer)*
  * `Palettes` — 4 indexed palettes (`Workshop`, `Night Amber`, `Night Red`, `Phosphor`) with pure OLED black night backgrounds.
  * `PixelBuffer` & `Sprites` — Crisp `12×18` hand-crafted indexed pixel sprites and beveled chamfered 7-segment bars.
  * `ParticleSystem` & `WorkshopRenderer` — State-edge sparks on bar mount, dust puffs on pickup, and coffee steam while idle.
* **`com.workerclock.android`** *(Thin Android Shell)*
  * `ClockView` — Nearest-neighbor integer-scaled blitter (`isFilterBitmap = false`), adaptive 12/24 FPS pacing, OLED burn-in orbit shift.
  * `MainActivity` — Sticky immersive fullscreen, `FLAG_KEEP_SCREEN_ON`, ambient light sensor auto-dimming, tap-to-show control strip.
  * `ClockDreamService` — Android Screensaver (`DreamService`) reusing `ClockView` automatically while docked/charging.

## Opening in Android Studio on Your PC
1. Copy the `worker-clock/` folder to your PC and remove/update `local.properties` (Android Studio regenerates it automatically with your local SDK path).
2. Open `worker-clock/` in Android Studio.
3. On your old Android phone:
   * Enable **Settings → Developer Options → USB Debugging** (and optionally **Stay awake** while charging).
   * Plug the phone into your PC and click **Run** in Android Studio.
4. *(Optional Screensaver Mode)* On the phone, go to **Settings → Display → Screen saver** and select **Worker Clock**.

## Controls on the Phone
Tap anywhere on the clock face to show the minimal control bar (auto-hides after 6 seconds):
* **`24H` / `12H`** — Switch hour format.
* **`HH:MM` / `HH:MM:SS`** — Switch between relaxed 1-worker minute mode and 2-worker seconds mode.
* **Theme button** — Cycle `Workshop`, `Night Amber`, `Night Red`, and `Phosphor`.
* **`Preview 23:59`** — Jump to `23:59:49` to watch the full 4-digit midnight rebuild on demand.
* **`1x` / `6x` / `20x`** — Speed up time for testing (`1x` resyncs to live time).

## Running Unit Tests
```bash
gradle testDebugUnitTest
```
