# Spec: Audia Scheduled Playback UI & UX Redesign

## 1. Objective

Transform the Scheduled Playback experience (`SchedulerScreen` and `AlarmDialog`) from a plain, generic flat form into an unmistakable **Audia Audiophile Studio Console** while preserving all Phase F0 safety, accessibility, volume-override, fade-envelope, and Room v12 persistence guarantees.

### Why the Current UI & UX Feel Underwhelming
1. **Unstyled generic controls:** `FilterChip` selectors for source type, volume presets (`25% / 50% / 75% / 100%`), and end limits use default Material3 styling instead of Audia's `SoftGold` (`#D4AF37`) + Liquid Glass (`GlassWhite`, `GlassBorder`) tokens.
2. **Flat vertical wall of text:** `AlarmDialog` stacks six sections inside one ungrouped `BlackSurface` (`#1A1A1A`) column without visual card hierarchy, while `SchedulerScreen` uses tall, plain `#1A1A1A` cards (~240dp+ each) with loose `Edit` / `Delete` text links.
3. **No visual acoustic feedback for Fade In / Volume / Fade Out:** Users configure gentle fade-in and fade-out durations via tiny `Off` / `10 sec` `DropdownMenu` buttons with zero visual curve showing how the audio ramps up, holds at target volume, and fades out.
4. **Awkward time/delay editing & unpolished schedule cards:** Switching times relies on vertical steppers without quick presets, the readiness warning banner (`batteryRestricted`, etc.) dominates the top of the screen permanently on devices with default OEM battery settings, and saved Audia Playlists (`MusicViewModel.allPlaylists`) are absent from the source picker (`TRACK`, `ALBUM`, `FOLDER`, `Pick tracks`).
5. **Weak live Preview & active session control:** Preview feedback is a bare single line of text instead of an acoustic status pill with live gain/progress feedback.

### Users & Success Outcomes
- **Primary users:** Listeners using Audia as a gentle sleep timer, morning music ritual, or study/focus timer on Android phones and tablets (one-handed portrait, landscape, 1.3x+ font scale, TalkBack).
- **Success outcome:** Creating or editing a schedule with exact volume, fade-in, fade-out, music source, and end limit feels effortless (<15 seconds), unmistakably matches Audia's OLED Black + Soft Gold + Liquid Glass studio aesthetic, and makes the fade curve visually obvious at a glance.

---

## 2. Tech Stack & Design System

- **Platform & UI:** Android (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`), Jetpack Compose (`Compose BOM 2025.09.01`), Material3.
- **Audia Brand Tokens (`ui/theme/Color.kt`, `Theme.kt`, `Type.kt`):**
  - Background: `BlackBackground` (`#000000`, True OLED Black)
  - Elevated Studio Surfaces: `#0F0F12`, `BlackSurface` (`#1A1A1A`), `BlackCard` (`#252525`)
  - Glass Overlays & Hairline Borders: `GlassWhite` (`#22FFFFFF`), `GlassBorder` (`#33FFFFFF`), subtle gold highlight `SoftGold.copy(alpha = 0.25f..0.45f)`
  - Primary Brand Accent: `SoftGold` (`#D4AF37`), `SoftGoldLight` (`#E6C547`), `SoftGoldDark` (`#B8962F`)
  - Typography: `OswaldFontFamily` (numeric time & volume readouts), `OutfitFontFamily` (headers, labels, body)
  - Status Tokens: `SuccessGreen` (`#4CAF50`), `WarningOrange` (`#FFB74D`), `ErrorRed` (`#CF6679`), `TextPrimary` (`#FFFFFF`), `TextSecondary` (`#B3FFFFFF`)
- **UI/UX Intelligence Applied:**
  - *ui-ux-pro-max (`Dark Mode OLED`, `jetpack-compose` stack, `ux` progressive disclosure):* True OLED contrast (`>= 4.5:1` body text, `>= 3:1` icons/borders), `48dp` minimum touch targets, immutable state passed to Composables, `Modifier.semantics` on custom controls, reduced-motion respect, safe-area clearance, no emojis as structural icons (vector icons only).
  - *ui-styling craft principles adapted to native Compose:* Group related controls into cohesive glass cards on an 8dp spacing rhythm (`8 / 12 / 16 / 24dp`), minimize redundant prose, let hierarchy (bold `Oswald` hero metrics + `SoftGold` active pills + acoustic curve Canvas) communicate state before text.

---

## 3. Commands

```powershell
# Default Kotlin & JVM regression gate
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug

# Full lint + connected Android device UI/service suite (requires ADB device)
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:connectedDebugAndroidTest

# Install debug APK to connected device
adb -s <SERIAL> install -r app\build\outputs\apk\debug\Audia-v9.1.3-debug.apk
```

---

## 4. Project Structure

| File | Responsibility in Scope |
|---|---|
| `app/src/main/java/com/eplaytime/app/ui/screens/SchedulerScreen.kt` | Redesigned schedule dashboard: top bar, hero/next-up summary card, compact collapsible readiness pill, active session meter, sleek studio `TaskCard`s |
| `app/src/main/java/com/eplaytime/app/ui/components/AlarmDialog.kt` | Redesigned modal studio sheet/dialog: grouped glass cards, time/delay selector, interactive source sheet (including Playlists), live acoustic fade-envelope visualizer, tactile fade chips, sticky Preview & Save bar |
| `app/src/main/java/com/eplaytime/app/ui/viewmodel/SchedulerViewModel.kt` | Expose playlist snapshot helper if needed (reusing `MusicViewModel.allPlaylists` / `PlaylistDao`), preview/session stop helpers |
| `app/src/androidTest/java/com/eplaytime/app/ScheduleDialogTest.kt` | Updated & expanded Compose UI tests (volume/fade interaction, curve/chip semantics, 1.3x font scale, landscape/compact reachability) |

*Out of scope:* `ScheduledPlaybackSession.kt`, `ScheduledPlaybackPolicy.kt`, `PlayTimeDatabase.kt` schema v12, `AlarmReceiver.kt`, `MusicService.kt` core audio engine (unless a UI read-only status field is already exposed via `SchedulePlaybackStatus`).

---

## 5. Proposed Visual & UX Design

### A. `SchedulerScreen` (Schedule Dashboard)
1. **Studio Header & Next-Up Summary:**
   - Clean OLED black canvas with subtle top radial gold glow (`SoftGold.copy(alpha = 0.08f)`).
   - Compact **Next Schedule / Active Session Hero Card** at top: shows live countdown or currently playing session with live volume/gain bar and one-tap **Stop** when active, or quick-create prompt when idle.
2. **Collapsible Readiness Strip (No Permanent Wall of Warnings):**
   - Only shown if Exact Alarm, Notifications, or Battery Optimization need attention.
   - Battery optimization notice can be minimized/collapsed to a single compact warning chip for the session; critical `Alarms & reminders` stays visible until granted.
3. **Refined `TaskCard` (Glass Console Cards):**
   - Dark glass card (`Color(0xFF121216)` + `1.dp` border `SoftGold.copy(0.28f)` when enabled, `GlassBorder` when off).
   - Top row: Large crisp `Oswald` time (`34.sp`, e.g., `06:30` + small `AM/PM` tag) paired with `SoftGold` pill `Switch`.
   - Middle: Track/Album/Folder/Playlist/Queue icon + 1–2 line title + clean compact **pill badges** (`56% Vol`, `In 10s`, `Out 15s`, `30m limit` or `End of song`, `Mon • Wed • Fri`).
   - Bottom strip: Concise status (`Next: Tomorrow 6:30 AM` or error/action hint) + compact `Edit` and `Delete` icon/text actions (`48dp` touch targets) without inflating card height.
4. **Atmospheric Empty State:**
   - Centered glass card with Audia gold accent icon, concise audiophile copy, and prominent `Create Schedule` CTA.

### B. `AlarmDialog` (Schedule Editor)
Grouped into **4 clean, scannable glass section cards** inside a sleek OLED studio sheet (`Color(0xFF0E0E12)` with `SoftGold` hairline border) + **sticky Preview & Save footer**:

1. **Card 1 — When (`Start playback`)**
   - Segmented glass pill switch: **At a time** | **After a delay**.
   - **At a time:** Large centered `Oswald` clock display (`06 : 30` + `AM/PM` toggle pills) with tactile `- / +` steppers (plus optional quick presets like `+15m`, `6:00 AM`, `10:30 PM` or keeping clean fast adjustment) and a 7-day pill row (`M T W T F S S` in canonical `MON..SUN` order, `48dp` targets, `SoftGold` active fill).
   - **After a delay:** Preset delay chips (`10m`, `15m`, `30m`, `45m`, `1h`) + custom Hour/Minute steppers, with live `"Starts at HH:MM AM/PM"` pill.
2. **Card 2 — Sound Source (`Choose music`)**
   - Styled `SoftGold` glass chips: `Track` | `Album` | `Folder` | `Playlist` | `Pick tracks`.
   - Tapping `Playlist` opens the user's saved Audia Playlists (`MusicViewModel.allPlaylists`) and resolves their tracks cleanly into the immutable `contentUris` snapshot.
   - Selected source preview card showing artwork/type icon, title, track count, and `"Change"` indicator.
3. **Card 3 — Acoustic Envelope (`Volume & Fades`)** *(Signature Audia feature)*
   - **Live Acoustic Envelope Visualizer (Compose `Canvas`):** Real-time gold-gradient curve dynamically drawing:
     - *Fade In ramp* (`0% → Target%` over `fadeInSeconds`)
     - *Target Volume plateau* (`targetVolume * 100%`)
     - *Fade Out ramp* (`Target% → 0%` over `fadeOutSeconds`)
     - Respects `accessibility` / reduced motion (instant vector curve, smooth animated transitions when motion enabled).
   - **Target Volume:** Bold `Oswald` `%` badge + custom gold slider (`0–100%`) + styled quick-select pills (`25%`, `50%`, `75%`, `100%`), plus concise single-line explanation (`"Overrides lower phone media volume safely"`).
   - **Fade In & Fade Out Controls:** Replace clunky `DropdownMenu` buttons with intuitive side-by-side / stacked tactile pill rows (`Off`, `5s`, `10s`, `20s`, `30s`) plus `- 5s / + 5s` fine steppers (`0–60s`) so users change fade times in **one tap** instead of opening a dropdown.
4. **Card 4 — End Limit (`Stop when`)**
   - Styled gold glass chips: `Music ends` | `15m` | `30m` | `45m` | `1h` | `2h` (including `5m` / custom parity if edited).
5. **Sticky Bottom Console Bar:**
   - Live compact preview indicator when previewing (`"Previewing • Live gain X%"`) + two balanced `48dp+` buttons:
     - Left: **Preview / Stop** (`OutlinedButton` with `SoftGold` border and real-time audio icon)
     - Right: **Save Schedule** (`Button` in solid `SoftGold` with high-contrast black bold text)

---

## 6. Code Style & Testing Strategy

- **Code Style:** Keep composable functions small and single-purpose (`ScheduleWhenCard`, `ScheduleSourceCard`, `ScheduleAcousticCard`, `FadeEnvelopeGraph`, `ScheduleStopCard`, `StyledGoldChip`). Reuse `PlayTimeTheme` tokens (`BlackBackground`, `BlackSurface`, `SoftGold`, `GlassBorder`, `OutfitFontFamily`, `OswaldFontFamily`) — no ad-hoc purple Material defaults.
- **Testing Strategy:**
  - Preserve all 60 JVM unit tests (policy, occurrence, update, filter, etc.).
  - Update `ScheduleDialogTest` to verify: target volume slider & chips, single-tap fade-in/fade-out pills & steppers, `Playlist` / `Track` selection, live Preview & Save callbacks, and `1.3x` font scale + compact height reachability without clipping.
  - Capture updated device screenshots of both `SchedulerScreen` and `AlarmDialog` on `SM-M315F` for visual verification.

---

## 7. Boundaries

- **Always:** Preserve `48dp` touch targets, TalkBack `contentDescription`/`stateDescription`, OLED dark contrast `>= 4.5:1`, immutable state, `.\gradlew.bat` build/test verification, and existing `AUDIA_CHECKPOINT.md` / `AUDIA_QA.md` discipline.
- **Ask first:** Modifying Room database schema (`version > 12`), changing `ScheduledPlaybackSession` audio logic, changing Play/Player screen design, or committing/pushing/tagging releases.
- **Never:** Introduce emojis as UI icons, break existing `ScheduledTask` data compatibility, downgrade contrast, or add third-party UI libraries without approval.

---

## 8. Success Criteria

1. Zero unstyled Material default (purple/gray) `FilterChip`s or plain ungrouped form walls remain in `SchedulerScreen` or `AlarmDialog`.
2. `AlarmDialog` includes a live `Canvas` Fade Envelope preview reacting immediately to Target Volume (`0–100%`), Fade In (`0–60s`), and Fade Out (`0–60s`).
3. Fade In and Fade Out durations can be changed in 1 tap via preset pills or `-5s/+5s` steppers without cramped `DropdownMenu`s.
4. Saved Audia Playlists are selectable again as a schedule source (`Playlist`).
5. All unit tests, lint (`0` errors), and Compose instrumentation tests (including `1.3x` font scale & small screen check) pass after implementation, verified visually with real screenshots on `SM-M315F`.

---

## 9. Open Questions (Needs Your Approval Before Coding)

1. **Modal presentation style for `AlarmDialog`:** Do you prefer a **full-height rounded studio bottom sheet** (`92%` screen height, easier one-handed reach) or the current **floating rounded glass dialog**?
2. **Time picker interaction:** In `"At a time"`, should we keep the **Hour / Min tactile `- / +` & swipe steppers + AM/PM pills** (upgraded visually with `Oswald` + glass card), or add **quick time preset chips** (e.g. `6:30 AM`, `7:00 AM`, `11:00 PM`) or the **system Clock Dial toggle**?
3. **Readiness banner (`Battery Saver`):** Should the Battery optimization prompt be **collapsible / dismissible per session** in `SchedulerScreen` so it stops cluttering the screen once acknowledged, while keeping critical `Alarms & reminders` prominent if missing?
