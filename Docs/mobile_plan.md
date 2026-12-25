# Mobile development plan

Status (23 December 2026): steps 1 to 7 are done. Step 8 still needs a physical phone.

This plan covers the interface and the sensors. Next: [API reference](api.md) and [API integration plan](api_integration_plan.md) (25 December 2026).

Design: [Jamvello mobile mockup](https://www.figma.com/design/G9i1GDqQX1w4I3tnsLItUQ/Jamvello-mobile-mockup)

## 1. Scope

**In:** the Android views (Jetpack Compose, MVVM) and GPS + MEMS sampling, with tests for sampling rates and for the interface being displayed.

**Out:** backend and REST calls, real authentication, audio playback, local database, uploading positions, background collection, iOS sensors. Screens run on fake in-memory data. All of these except background collection and iOS sensors are now planned in the [API integration plan](api_integration_plan.md).

## 2. Starting point

`src/mobile` started as a Kotlin Multiplatform template (`androidApp`, `shared`, `iosApp`).

| Code | Location |
|---|---|
| Screens, ViewModels, models, fake repositories, filter, motion and rate logic | `shared/src/commonMain` |
| Reading the accelerometer and GPS | `shared/src/androidMain` |
| Location permissions in the manifest | `shared/src/androidMain` (merged into the app) |
| Activity | `androidApp` |

The UI goes in `commonMain` because the template already does this, and the Compose API is the same. iOS stays possible, but is neither built nor tested here (it needs a Mac).

## 3. Screens and navigation

```
Login ──> Nearby (home) ─┬─ Explore
                         ├─ Listening ──> Queue
                         └─ You ─┬─> Playlists ──> Playlist detail
                                 ├─> Friends ──> Friend profile
                                 └─> Profile settings
```

After login, Login is removed from the back stack: Back from home leaves the app.

| Screen | Source | Content |
|---|---|---|
| Login | New | Form and button. Any non-empty input is accepted; nothing is sent or stored |
| Nearby (home) | Figma | Map of nearby users. The sheet shows the most recently played song around the user, or the neighbour they tap |
| Explore | Figma | Districts by distance, and search |
| Listening | Figma | Player with seeking (tap or drag the loudness graph), listeners, queue and the shared queue setting |
| You | Figma | Places, links to the new pages, sharing toggles. The Settings button is an addition |
| Playlists / detail | New | List of playlists; songs of one playlist |
| Friends | New | List of friends with what they are playing, if visible |
| Friend profile | New | What they are playing, distance and shared playlists. Nothing is shown if they keep their music private |
| Profile settings | New | Profile information and default privacy level |

New screens reuse the mockup's colours, typography and components. Lists have an empty state.

**Privacy levels (proposal):** *Everyone nearby*, *Friends only*, *Private*. The initial value is *Everyone nearby*, because the mockup shows the user as visible to neighbours and friends. Changing the default applies at once. The choice is lost when the app process ends, until storage is added. The API has several settings instead of one level; see the [proposed mapping](api.md#11-what-the-app-shows-that-the-api-does-not-provide).

**Limits of the sample data:** the map's coastline is one drawing made for the six sample neighbours, so real people will need it to be generated. The API gives distance ranges without a direction, so metres and true positions will not be available. No audio plays, so the player's position only changes when the user moves it.

## 4. Architecture

```
Composable screen <── StateFlow<UiState> ── ViewModel <── Repository (interface) <── Fake
        └────────────── user actions ──────────^
```

- Each screen is split into a route (gets the ViewModel) and a stateless composable (takes state and callbacks). Tests and previews use the stateless one.
- Dependencies are passed by constructor from one small container; no DI framework for this size.
- New dependencies: Navigation Compose (multiplatform), Play Services Location, coroutines-test, Compose UI test.

```
com/jamvello/
  ui/theme  ui/components  ui/navigation
  ui/login  ui/nearby  ui/playlist  ui/friends  ui/profile
  data/     models, repository interfaces, fakes
  sensors/  filter, motion detector, rate policy, interfaces
```

## 5. Sensor sampling

```
Accelerometer ─> 10 Hz limiter ─> low-pass ─> motion detector ─> moving?
                                                                  │
                                          GPS interval: yes 1 s / no 5 s
```

**MEMS, 10 Hz.** Register the accelerometer at 100,000 µs. Android treats this as a hint and may deliver faster, so a limiter driven by the event timestamps keeps one sample per 100 ms slot. It cannot create missing samples: a sensor slower than 10 Hz stays slower, which the on-device test would reveal.

**Filter.** First-order low-pass per axis, `y = y + a (x - y)`, with `a = 0.7` (cutoff about 2.2 Hz at 10 Hz). Avoid a 5-sample moving average: at 10 Hz it completely cancels 2 Hz, which is about walking cadence, and would hide the motion we need to detect.

**Motion detector.** Standard deviation of the filtered acceleration magnitude over the last 2 s (20 samples). Gravity is constant, so it drops out.
- Becomes *moving* above 0.5 m/s² for 1 s.
- Becomes *still* below 0.3 m/s² for 5 s.
- The two thresholds stop the GPS rate from flapping. All values are starting points to tune on a real phone.

**GPS.** Fused Location Provider at high accuracy: 1,000 ms when moving (1 Hz), 5,000 ms when still (0.2 Hz). The minimum interval is set to the same value so other apps cannot make updates arrive faster. The request is replaced only when the motion state changes. The app starts as *still*.

**Lifecycle and permissions.** Sampling runs only after login and while the app is visible. Location is requested on Nearby, with a short explanation. If denied, or if only approximate location is granted, the UI remains usable and shows a notice; the GPS rate is not guaranteed in that case.

**Known limit.** An accelerometer sees little motion in a smooth car or train, so GPS could stay at 0.2 Hz. A later fix is to also treat GPS speed above about 1 m/s as motion. It is not included, because the requirement assigns this decision to MEMS.

## 6. Tests

**Sampling, host tests** (synthetic timestamps, no device):

| Test | Pass condition |
|---|---|
| Limiter with 50 Hz, 10 Hz with jitter, and irregular input | 10 Hz ± 5% averaged over 10 s |
| Low-pass | Constant input unchanged; high-frequency noise reduced |
| Motion detector | Still, walking (2 Hz) and near-threshold signals give the right state, without flapping |
| GPS policy | Moving requests 1,000 ms; still requests 5,000 ms; one new request per change |

**Sampling, on device:** measured MEMS rate 10 Hz ± 10% over 10 s. GPS: 1 Hz and 0.2 Hz ± 20%, measured over 30 s and 60 s with the motion state forced. The emulator needs a simulated route; the final check is on a physical phone outdoors.

Run them with `./gradlew :shared:connectedAndroidDeviceTest`, with the screen unlocked. On the emulator, play a route while they run, sending positions several times per second: sparse positions lower the measured GPS rate. The tests open an activity because Android withholds location from apps that are not visible.

Emulator results, 23 December 2026: MEMS 10.0 Hz, GPS 0.96 Hz moving and 0.197 Hz still. The emulator's accelerometer runs at 15 Hz, so its samples are 66 or 133 ms apart, averaging 100 ms. Not yet measured on a phone.

**Interface, on the emulator:** for every screen, its key elements are displayed with fake data. Also: login opens Nearby, every destination is reachable, Back works, a selected privacy level appears selected. Visual match with Figma is checked by comparing screenshots by eye.

## 7. Steps

| # | Step | Done when |
|---|---|---|
| 1 | Read Figma: screens, colours, type, assets | Screens and assets are known |
| 2 | Dependencies, theme, shared components, navigation, fakes | App opens and moves between empty screens |
| 3 | Login and Nearby | Match the mockup; UI tests pass |
| 4 | Remaining mockup screens | Same |
| 5 | Playlists, Friends, Profile settings | UI tests pass |
| 6 | Limiter, filter, motion detector, GPS policy | Host tests pass |
| 7 | Android sensor sources, permissions, lifecycle | On-device rate tests pass |
| 8 | Full check on emulator and phone | All tests pass; thresholds tuned |

Step 6 does not depend on steps 1–5 and can be done at any time.

## 8. To confirm

1. **Most recently played song:** built as the latest song started by someone nearby, which is what the mockup's sheet shows. The API does not say when a song started, so this needs an addition to the contract.
2. **Privacy levels:** are the three proposed the right ones? The API controls separately who sees what I play and who can edit my queue, so one level no longer has to control both.

Both are listed with the other open points in the [API integration plan, section 8](api_integration_plan.md#8-decisions-needed).
