# Scheduled Playback volume and fades research

Date: 2026-12-05 (Asia/Dhaka). Scope: the user's requested investigation before implementation planning.
Status: **Research complete; behavior NOT VERIFIED on hardware.** No application code, schema,
dependency, version, release tag or installed app was changed in this investigation.

## Requested outcome

At the scheduled time, play the saved content at its saved target volume even when the phone's
media volume was previously low. Fade from silence to that level over the configured interval;
fade down before automatic completion and stop. The user's examples were 56% or 100% and a
10-second fade. Fade-in duration, fade-out duration and total playing duration are separate values.
The example does not establish a final fade-out duration or a repeat-until-dismissed requirement.

Recommended additional behavior, pending product agreement: restore the pre-session volume on
completion, respect volume-key changes made during the session, keep an immediate Stop action,
and make headphone/output limitations visible before saving.

## Current implementation, traced from source

1. `AlarmDialog.kt:105` holds the volume, fade-in and stop settings. The volume slider is 0–100%;
   fade-in is Off or 5–60 seconds in five-second steps (`:293`, `:312`). Stop choices are When
   finished, 30 minutes, 1 hour and 2 hours (`:329`). There is no schedule fade-out control.
2. `SchedulerViewModel.kt:55` and `:120` save these settings in `ScheduledTask`. The task stores
   `targetVolume`, `fadeInSeconds`, `stopAfterMinutes` and `originalSystemVolume`; no fade-out,
   scheduled track position or absolute stop deadline is stored (`ScheduledTask.kt:18`).
3. `AlarmScheduler.kt:31` registers `setAlarmClock()` after an exact-alarm access check. Waiting
   does not require a continuously running player/service.
4. `AlarmReceiver.kt:60` reloads the task, checks it is enabled, validates readable content,
   registers the next recurrence and forwards the saved settings to `MusicService`.
5. `MusicService.kt:114` snapshots and changes **STREAM_MUSIC**, including when its old index is
   low. It caps the requested fraction at 0.5 when certain connected output types are present,
   calculates `floor(maxIndex * fraction)`, and sets that index. It then replaces the queue,
   starts player gain at zero and raises gain to 1 over the requested fade-in (`:204`, `:218`).
   The target fraction is not applied twice in this path.
6. Stop, queue completion and the timer stop playback without a scheduled fade-out (`:94`,
   `:239`, `:645`). `finishScheduledSession()` attempts to restore the old media index (`:693`).
   The timed option is an upper bound: a shorter selected queue finishes sooner, with repeat Off.
7. The player uses `USAGE_MEDIA`, automatic audio focus and noisy-route handling (`:787`).
   An alarm-clock trigger does not change those playback attributes.
8. The Player's separate Sleep Timer fades for four seconds from `MusicViewModel.kt:1444`.
   That ViewModel coroutine is not the scheduler's background stop implementation.

## Findings and priority

These are static findings and inferred consequences, not newly reproduced device incidents.

| Priority | Finding and source | User impact / required repair |
|---|---|---|
| P1 | System volume is raised at `MusicService.kt:140`, before the existing player is stopped/muted at `:206`/`:212`. | Existing Audia playback can briefly get louder at the trigger. Quiesce existing playback before changing shared volume; also review interaction with other media apps. |
| P1 | The schedule has no fade-out field or stop envelope; `:243` stops directly. | The requested gentle ending is missing. Start a fade before the planned end and finish only after silence. Natural completion needs advance knowledge of the final item's remaining duration; `STATE_ENDED` is too late. |
| P1 | `getDevices(GET_DEVICES_OUTPUTS)` plus a 50% cap at `:129`–`:138`. | A saved 56%/100% can silently become at most 50%. A2DP speakers also match; connected outputs do not establish the active route. BLE headsets are absent from this list. Define and display a route-aware headphone policy. |
| P1 | Fade runs on elapsed coroutine delays immediately after `prepare()`; it checks only `playWhenReady` and assigns gain 1 after breaking (`:218`–`:235`). | Buffering/focus suppression can consume the quiet part before audible playback. Pausing can cause the next resume to use full gain. Base the envelope on an explicit playback/session policy and never finalize a cancelled/interrupted fade at full gain. |
| P1 | A new alarm overwrites `activeScheduledTaskId`/`previousSystemVolume` before resolving an existing session (`:111`, `:118`). | Overlapping/duplicate triggers can lose the real original volume or leave the old task recoverable. Use cycle identity and deterministic replacement/duplicate rules. |
| P1 | Volume snapshot is written asynchronously while the system change happens immediately (`:121`, `:140`); failed restoration still clears its saved record (`:696`–`:710`). | A crash can leave changed volume without a durable original, or discard a failed restoration. Persist the snapshot before override and retain a recoverable restore result. |
| P1 | Recovery reuses the entire original timeout (`:740`), seeks only to the track start (`:753`), and has no age/deadline check. | A crash can extend the run or replay older content. Persist position and a bounded end/recovery policy; never restart an expired session. |
| P1 | `MusicService` is exported (`AndroidManifest.xml:73`); raw alarm actions accept incoming extras without the MediaSession controller checks (`MusicService.kt:89`). | A separate app may reach the alarm control path, subject to Android start restrictions. Enforce a private/authenticated command boundary and validate persisted task/cycle, finite volume, durations and local URIs. External-app exploitation was NOT TESTED. |
| P2 | Volume setting errors are logged but playback proceeds (`:142`); no fixed-volume check or read-back exists. | The displayed target can disagree with actual playback. Detect unsupported/blocked/clamped changes and report a polished, actionable result. |
| P2 | `floor(maxIndex * fraction)` is called an exact match (`:138`–`:141`). | On a hypothetical 15-step output, 56% maps to index 8, approximately 53% of the index range. Use a documented nearest-supported-step policy and show effective limits; this is not a sound-pressure percentage. |
| P2 | The scheduler notification uses a high-importance channel with no explicit silence (`:162`). | A notification alert can precede the music fade depending on channel settings. Use deliberate silent playback notifications; account for existing user-owned channel settings. |
| P2 | `finishScheduledSession()` always restores the original index (`:696`). | A deliberate user volume change can be overwritten. Decide ownership/restoration rules, including output changes; do not repeatedly force volume while playing. |
| P2 | UI play/pause fades and Sleep Timer can write the same player gain (`MusicViewModel.kt:1172`, `:1228`, `:1444`). Normal queue replacement does not finish the scheduled session. | Competing fades or an old schedule timer can affect later user-selected playback. Keep scheduled volume/timing in the service and explicitly end or transfer session ownership. |
| P2 | `onDestroy()` does not cancel `serviceScope` (`MusicService.kt:871`). | Scheduled jobs can outlive the service instance. Define cleanup and durable state writes without relying on `onDestroy()` being called after process death. |

## Android platform research

- System volume uses integer indices; player volume is a separate gain. `setStreamVolume()` can
  be ineffective on fixed-volume devices and can throw if a change would toggle DND without policy
  access. It is not a universal DND bypass. `getDevices()` lists connected outputs. These constraints
  support read-back and explicit output handling rather than the current “exactly” claim.
  [AudioManager reference](https://developer.android.com/reference/android/media/AudioManager).
- A player gain of 1 leaves the signal unchanged; it does not force the system stream to maximum.
  Media3 automatic audio-focus handling accepts media/game usage. A future `USAGE_ALARM` mode
  therefore needs a separately designed focus policy, not a one-line attribute switch.
  [Media3 Player reference](https://developer.android.com/reference/androidx/media3/common/Player).
- Media, notification and wake-up alarm usages have different semantics. Keep Scheduled Playback
  on the existing media path for the smallest repair satisfying low-media-volume playback; consider
  a separate explicit wake-up mode only if that broader behavior is requested. Neither choice
  establishes permission to override all DND or device restrictions.
  [AudioAttributes reference](https://developer.android.com/reference/android/media/AudioAttributes).
- `playWhenReady` is intent, while `isPlaying` also depends on readiness and suppression. This
  distinction explains the current fade timing risk.
  [Player events](https://developer.android.com/media/media3/exoplayer/listening-to-player-events).
- Exact alarms support time-critical, user-requested work, including leaving idle modes. Exact-alarm
  access can be absent or revoked; revocation cancels future exact alarms. Preserve the current
  access check and surface a readiness failure. Trigger delivery and audible playback are separate
  gates; power-off/force-stop must not be advertised as supported guarantees.
  [Schedule alarms](https://developer.android.com/develop/background-work/services/alarms).
- Android 15 cancels pending intents when a package is force-stopped, and user interaction is
  needed to leave the stopped state. Re-register after the app is usable again; do not claim
  force-stop recovery as ordinary process-restart recovery.
  [Android 15 stopped-state changes](https://developer.android.com/about/versions/15/summary).
- For target API 35+, background audio focus requires a foreground service or the top app. Starting
  foreground playback must succeed before expecting audible playback; logging and ignoring a
  foreground-start failure is not a verified fallback.
  [Audio focus](https://developer.android.com/media/optimize/audio-focus).
- High-importance channels can sound. Existing channel behavior is controlled by the user after
  creation, so changing constructor defaults does not repair existing installations by itself.
  [Notification channels](https://developer.android.com/develop/ui/compose/notifications/channels).

## Proposed behavior for the planning discussion

Example only: target 56%, fade-in 10 seconds, stop after 30 minutes, fade-out 10 seconds.
Assume sufficient playable content; otherwise the final content ends the session sooner. Retain
that upper-bound behavior unless the user explicitly wants repeat-until-timeout playback.

1. Validate the saved task/cycle, content, output and required access. Resolve duplicate/overlapping
   sessions, stop competing gain jobs, and silence/stop prior Audia playback.
2. Persist the original output/stream state and session deadline before changing it. Apply the
   saved target once, within the agreed output policy, and read back the effective setting.
3. Prepare the queue silently. On actual playback, fade gain from zero to unity over ten audible
   seconds. Buffering/focus loss must not silently complete the fade. Off means no artificial delay.
4. Play at the effective target. Manual volume keys remain authoritative; no loop fights the user.
5. Start fade-out ten seconds before the agreed deadline; reach zero and stop at the deadline.
   The example uses an absolute 30-minute deadline after the first audible start, including later
   pauses. This proposed timing policy needs product agreement. Recovery must preserve that end.
6. For When finished, fade the final item before its known end, accounting for playback speed and
   seeks. Clamp fades for very short content; document a fallback when duration is unavailable.
7. Stop/clear the queue, release focus as appropriate, finalize durable state, and restore original
   volume if the session still owns it. User Stop remains immediate. Error cleanup must be equally
   deterministic. Do not automatically resume unrelated previous music without an explicit policy.

The proposed UI needs separate Fade in and Fade out settings plus clear Target volume, Stop after,
headphone/output limitation and Preview wording. Keep changes within the existing dialog/Player,
48dp accessible controls and reduced-motion behavior. Audio fades should not depend on decorative
system animation settings. Preview must use the same service behavior and always restore state.

## Implementation scope and dependencies, when authorized

- First settle: media playback versus a separate wake-up mode; visible headphone cap/override
  policy; independent fade durations; hard-end versus audible-duration timing; manual volume,
  overlap, takeover and recovery behavior. The recommendations above are a proposal, not approval.
- Keep the existing single `MusicService` player. Add only the session/envelope logic needed for
  these behaviors. No additional player, dependency, scraping, network service or DSP is needed.
- Expected callers/files: `AlarmDialog`, `SchedulerScreen`, `SchedulerViewModel`, `ScheduledTask`,
  `ScheduledTaskDao`, `PlayTimeDatabase`, `DatabaseModule`, `AlarmReceiver`, `AlarmScheduler`,
  `MusicService`, `MusicViewModel`, manifest/private command boundary, and focused JVM/device tests.
- The database currently is v11 with `exportSchema = false` (`PlayTimeDatabase.kt:35`). Any new
  saved fade-out/deadline/position state requires an explicit forward migration and populated
  migration tests; cover existing v8→v9→v10→v11 data as well. SavedQueue's `activePositionMs`
  does not provide that field for ScheduledTask.
- Include queue, lifecycle, focus/route, notification, process-death and controller/input-boundary
  regressions. Reconcile evidence with F0 before advancing unrelated roadmap phases.

## Acceptance matrix

All device/audio rows below are **NOT TESTED** in this research session.

| Case | Required evidence |
|---|---|
| Old media index 0/low/high; target 10%, 56%, 100% | Before/target/read-back/restored indices, route and timings; no accidental double scaling. |
| Fade Off/5/10/60 seconds | Recorded monotonic gain envelope, audible start timing, no start spike; Off adds no 100ms delay. |
| Automatic timed end and natural queue end | Fade reaches silence before stop, correct final item, no next item starts, duration/speed/seek edge cases. |
| Buffering, pause/resume, calls and focus loss | No full-volume jump; agreed timing and restoration behavior. |
| Speaker, wired, USB, A2DP speaker/headset, BLE | Actual route identified; cap visible; connect/disconnect and route-specific restore tested. |
| Stop/lock-screen controls, app closed/recents, normal playback takeover | Immediate Stop; no stale fade/timer changes later songs; no UI dependency. |
| Duplicate and overlapping schedules | One owner per cycle, deterministic replacement, original volume restored exactly once. |
| Process killed during snapshot/override/fade/play/stop | Durable original state and bounded recovery; no expired replay, deadline extension or lost track position. |
| DND variants, fixed/clamped volume, denied/revoked access | Clear actual outcome; no promise of a bypass or false readiness/success. |
| Reboot/time/timezone change, idle/Doze, missing media | Correct registration and honest missed/unavailable state. |
| External controller and explicit alarm-intent payloads | Intended Auto/system transport works; unauthorized alarm control/invalid URI, NaN/infinite volume and excessive duration rejected. |
| Existing populated database upgrades | Songs, favorites, playlists, schedules, caches and new defaults preserved. |
| Accessibility/responsive/reduced motion | Readable settings and targets; audio fades retained with visual motion reduced. |
| Audio quality, performance and battery | Captured output envelope plus measured overhead on representative hardware. |

## Executed evidence and next task

- `git status --short` before work: empty; reviewed the required roadmap/decisions/tasks/QA/diary.
- Static trace and repository searches covered scheduling UI → persistence → AlarmManager → receiver
  → service → stop/recovery, and all schedule volume writers plus the existing Sleep Timer.
- The only scheduler JVM tests found are three occurrence-calculation tests. No existing focused
  tests establish volume override, fade-out, restoration, overlap or process-death correctness.
- Baseline command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` — **BUILD SUCCESSFUL
  in 9m 7s**, exit 0; 53 actionable tasks (4 executed, 49 up-to-date). Debug APK assembled.
  `testDebugUnitTest` was **UP-TO-DATE**, not newly executed. Existing XML results contain 12 suites,
  53 tests, 0 failures/errors/skips. This is a build baseline, not new schedule behavior evidence.
- `git diff --check` passed (exit 0). Gradle reported existing deprecated features that need work
  before Gradle 10; no toolchain change was attempted. Final status contains only the four research/
  handoff documentation files. Existing unrelated source was preserved.
- Physical-device, Android Auto, migration instrumentation, performance, battery, accessibility,
  responsive and audio-quality execution: **NOT TESTED**. No loud playback/device changes were made.

Exact next task for this request: agree the scheduling behavior above, then implement the startup
volume/ownership repair with focused regression tests before adding persisted fade-out. The user
asked for research before implementation, so application changes remain pending that discussion.
Canonical broader gate remains **F0**; the first outstanding F0C persistence task is exported schemas
and populated migration coverage (now through v11), followed by the remaining security/recovery work.
