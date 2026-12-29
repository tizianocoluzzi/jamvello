# Mobile development plan

Status (23 December 2026): steps 1 to 7 are done. Step 8 still needs a physical phone. Text resources, typed errors and the dark theme were added on 27 December 2026, and the theme choice and developer options on 28 December 2026 (section 4).

This plan covers the interface and the sensors. Next: [API reference](api.md) and [API integration plan](api_integration_plan.md) (25 December 2026).

Design: [Jamvello mobile mockup](https://www.figma.com/design/G9i1GDqQX1w4I3tnsLItUQ/Jamvello-mobile-mockup)

## 1. Scope

**In:** the Android views (Jetpack Compose, MVVM) and GPS + MEMS sampling, with tests for sampling rates and for the interface being displayed.

**Out:** backend and REST calls, real authentication, audio playback, local database, uploading positions, background collection, iOS sensors. Screens run on sample data or, in debug builds, on a server chosen in the app. All of these except background collection and iOS sensors are covered by the [API integration plan](api_integration_plan.md), which says what is built.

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
| Login | New | Form and button. With sample data, any non-empty input is accepted. With a server, the part of the email before @ selects a development account; the password is never sent. The button that opens the server page exists only with [developer options](#developer-options). |
| Nearby (home) | Figma | Map of nearby users. The sheet shows the most recently played song around the user, or the neighbour they tap |
| Explore | Figma | Districts by distance, and search |
| Listening | Figma | Player with seeking (tap or drag the loudness graph), listeners, queue and the shared queue setting |
| You | Figma | Places, links to the new pages, sharing toggles. The Settings button is an addition |
| Playlists / detail | New | List of playlists; songs of one playlist |
| Friends | New | List of friends with what they are playing, if visible |
| Friend profile | New | What they are playing, distance and shared playlists. Nothing is shown if they keep their music private |
| Profile settings | New | Four sections: Appearance (theme), Privacy (default privacy level), [Developer options](#developer-options) (test sounds and server, debug builds only) and Account (log out) |

New screens reuse the mockup's colours, typography and components. Lists have an empty state.

**Privacy levels (proposal):** *Everyone nearby*, *Friends only*, *Private*. The initial value is *Everyone nearby*, because the mockup shows the user as visible to neighbours and friends. Changing the default applies at once. The choice is lost when the app process ends, until storage is added. The API has several settings instead of one level; see the [proposed mapping](api.md#11-what-the-app-shows-that-the-api-does-not-provide).

**Limits of the sample data:** the map's coastline is one drawing made for the six sample neighbours, so real people will need it to be generated. The API gives distance ranges without a direction, so metres and true positions will not be available. Sample songs have no audio, so a debug build plays a generated test melody unless Test sounds is turned off. A release build has no test melody.

## 4. Architecture

```
Composable screen <── StateFlow<UiState> ── ViewModel <── Repository (interface) <── Fake
        └────────────── user actions ──────────^
```

- Each screen is split into a route (gets the ViewModel) and a stateless composable (takes state and callbacks). Previews use the stateless one. Only `ProfileSettingsScreen` has them: light, dark, and without developer options. The interface tests open the whole app.
- Dependencies are passed by constructor from one small container; no DI framework for this size.
- New dependencies: Navigation Compose (multiplatform), Play Services Location, coroutines-test, Compose UI test.

```
com/jamvello/
  ui/theme  ui/components  ui/navigation
  ui/login  ui/nearby  ui/playlist  ui/friends  ui/profile
  data/     models, repository interfaces, fakes
  sensors/  filter, motion detector, rate policy, interfaces
```

### Text and translations

All text the user sees, including descriptions for screen readers, is in `shared/src/commonMain/composeResources/values/strings.xml`. Screens read it by key with `stringResource`, or with `pluralStringResource` when the wording depends on a number. Keys start with the screen's name, such as `explore_empty`; shared texts start with `common_`, `tab_` or `failure_`.

- **English only for now.** A translation would be a second `strings.xml` in a folder such as `values-it`; the phone's language would then select it, with no code change.
- Names of songs, people and places are data, so they are not in this file. The same is true of the "Saved songs" playlist: the app finds it on the server by that exact name, so it must not be translated.
- The interface tests look for the English text, so they need a phone or emulator that shows the app in English.

### Errors

Repositories and ViewModels say *what* went wrong; only the interface chooses the words.

```
server error code ─> ApiException ─> Failure(reason) ─┬─> Load.Failed ─> message and "Try again" on the page
                                                      ├─> Message ─────> short message at the bottom (snackbar)
                                                      └─> LoginError, ServerError ─> message in the form
```

- `Failure` (`data/Failure.kt`) holds a reason from a fixed list, such as `NETWORK` or `PLAYLIST_FULL`. `ui/FailureText.kt` turns the reason into text.
- If the app has no words for a server error, the reason is `OTHER` and the server's own message is shown. That message is not translated.
- If a refresh fails, the page keeps the old content and says so.
- `LoginError` and `ServerError` also cover mistakes found before calling the server, such as a missing email or an invalid address.
- Playback errors follow the same path: the player reports a `Failure`, shown at the bottom of the screen.

The server codes are listed in the [API reference](api.md#errors).

### Light and dark theme

The user chooses *Light*, *Dark* or *System* in Profile settings, under Appearance. *System* is the initial value and follows the phone. The choice applies at once. `data/ThemeSetting.kt` saves it on the phone, so it survives a restart and a logout.

Light is the mockup's sea chart by day. Dark is the same chart as a dark ocean, and is not in the mockup.

Screens ask for a colour by its role, through `ChartColors`. The values of both themes are in `ui/theme/ChartColors.kt`:

| Role | Used for | Light | Dark |
|---|---|---|---|
| `OpenWater` | Page background | `#EEF6F8` | `#071826` |
| `Swell`, `Shoal` | Shallower water; `Swell` also for secondary buttons | `#D3E8EF`, `#A3CFE0` | `#143A52`, `#1A4F6B` |
| `Foreshore`, `Land` | Coast and islands | `#A8CFAE`, `#F6DE93` | `#285F5B`, `#565843` |
| `Paper` | Sheets, dialogs, navigation bar | `#FFFFFF` | `#0E2738` |
| `Ink`, `Slate` | Main and secondary text and icons | `#15263F`, `#4A5D75` | `#E6F1F5`, `#A9BFCD` |
| `Signal` | The magenta accent: main buttons, selected items | `#BF1363` | `#FF3D94` |
| `OnSignal` | Text and icons on `Signal` | `#FFFFFF` | `#071826` |
| `SignalTextOnMap` | Small accent text on the map. Dark uses `Ink`, because `Signal` is hard to read there | `#BF1363` | `#E6F1F5` |

- Drawings with several colours, or in the accent colour, have a second version in `composeResources/drawable` whose name ends in `_dark`, which repeats the dark values. Change both together. `ui/theme/ChartDrawables.kt` picks the right one. A `drawable-dark` folder would not work, because it follows the phone and not the choice made in the app. Drawings of one colour are tinted by the code. The PNG islands are the same in both themes.
- `androidApp/src/main/res/values` and `values-night` set the window colour shown before the first frame. `MainActivity` then makes the window background and the icons of the system bars follow the chosen theme.
- **Known limit:** Android draws the start-up window before the app runs, so it uses the phone's theme. If the user chose the other one, the phone's theme is visible for a moment.

### Developer options

These are tools for testing: the Test sounds switch and the server address. They exist only when `AppContainer.hasDeveloperOptions` is true. The Android app sets it from `BuildConfig.DEBUG`, so it is true in debug builds and false in release builds.

Without developer options:

- Profile settings has no Developer options section, and the login page has no server button. The server page is not in the navigation at all.
- A server address or Test sounds choice saved earlier by a debug build is ignored, but not deleted.
- The message for a song without audio does not mention Test sounds.

**Known gap:** the app has no production server address. A release build can therefore only use the sample data, without sound.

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

Run them with `./gradlew :shared:connectedAndroidDeviceTest`, with the screen unlocked. On the emulator, play a route while they run, sending positions several times per second: sparse positions lower the measured GPS rate. The tests open an activity because Android withholds location from apps that are not visible. All device tests on the emulator need plenty of free memory and should not run next to a build.

Emulator results, 23 December 2026: MEMS 10.0 Hz, GPS 0.96 Hz moving and 0.197 Hz still. The emulator's accelerometer runs at 15 Hz, so its samples are 66 or 133 ms apart, averaging 100 ms. Not yet measured on a phone.

**Logic, host tests** (no device), added on 27 and 28 December 2026:

| Test | Checks |
|---|---|
| `ApiExceptionTest` | Each server code gives the right reason; the server's message is kept only for unknown codes |
| `RefreshableTest` | A failed refresh keeps the old content; trying again after a first failure shows loading |
| `MessagesTest` | A failed action is reported; messages wait for the screen and keep their order |
| `LoginViewModelTest`, `ExploreViewModelTest`, `ServerViewModelTest` | Input checks, busy and error states, search after a pause in typing, trying again. Connecting to a server is not covered |
| `ThemeSettingTest` | The theme choice is saved; a missing or unknown value means *System* |
| `AppContainerTest`, `TestSoundTest` | Without developer options the saved server and Test sounds are ignored but kept; the theme survives a logout and a change of server |

Run all host tests with `./gradlew :shared:testAndroidHostTest`. Result on 28 December 2026: 74 passed. The 6 tests in `RealServerTest` were skipped, because they need a running server, given in `JAMVELLO_SERVER`. The other ViewModels have no direct tests.

**Interface, on the emulator:** for every screen, its key elements are displayed with fake data. Also: login opens Nearby, every destination is reachable, Back works, a selected privacy level appears selected. Visual match with Figma is checked by comparing screenshots by eye.

Emulator results, 27 December 2026:

- **Light theme:** the 18 interface tests and 3 playback tests passed after the text change, before the theme change. Nine screens then looked identical, pixel by pixel, before and after the theme change.
- **Dark theme:** the interface tests are **not completed**. The only run passed 6 of 18, then the emulator's graphics driver crashed because the computer ran out of memory, so the run is invalid. Checked by hand and with screenshots: nine screens, changing the system theme in both directions while the app is open, the snackbar, a dialog and a switch turned off.

On 28 December 2026 two interface tests were added, for the theme choice and for the app without developer options, which makes 20. They compile, but the interface tests have **not been run** since the settings changed.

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
