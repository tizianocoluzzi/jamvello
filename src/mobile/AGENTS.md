# Jamvello mobile: rules for coding agents

These rules cover `src/mobile` and the project documentation in `Docs/`. Paths are relative to the repository root. `<main>` stands for `src/mobile/shared/src/commonMain/kotlin/com/jamvello`.

Jamvello is a music player that shows what people nearby are listening to. This is the Android client: Kotlin Multiplatform, Compose Multiplatform, MVVM. Almost all code is in `shared`; `androidApp` only holds the activity.

## Limits

- **Stay in the mobile scope.** Do not edit `src/backend`, `src/notes` or any other teammate's work unless the user explicitly asks for it. Reading them is fine.
- **Ask the user first** before you commit, push, add or upgrade a dependency, or change the project's goals, scope or requirements.
- **iOS is not relevant now.** Do not add, fix or test iOS code. Do not delete it either. Keep Android imports out of `commonMain`; prefer an interface passed through `AppContainer` over a new `expect` declaration.
- **The code describes today; the plans describe a direction.** `Docs/api_integration_plan.md` contains ideas that were not adopted, such as splitting `MusicRepository` and the `simulator` module. Do not start them without the user's approval.
- Never log tokens, media URLs or coordinates.

## Architecture

```
Screen (stateless composable) <── StateFlow ── ViewModel <── Repository interface <─┬─ Fake (sample data)
        └──────────────── callbacks ─────────────^                                  └─ Server ── CloudApi
```

- `App.kt` holds navigation, creates the ViewModels and passes state and callbacks to the screens. Screens never receive a ViewModel or a repository.
- `AppContainer.kt` wires dependencies through constructors. There is no DI framework.
- An `AppSession` runs on sample data or on a server. A change to a repository interface needs both implementations.
- `Load<T>` represents loading, failed and ready data. `Refreshable` keeps the last good value when a refresh fails.
- Repositories throw `ApiException`. ViewModels catch it, usually through `launchReporting`.
- The theme is the user's choice (`AppContainer.theme`), not the phone's. Testing tools must depend on `AppContainer.hasDeveloperOptions`, which is false in release builds.

## Agents and ownership

| Agent | Owns |
|---|---|
| `mobile-ui` | `<main>/App.kt`, `<main>/ui/**` except the files listed under `mobile-backend`, `commonMain/composeResources/**`, `androidApp/**` resources |
| `mobile-backend` | `<main>/data/**`, `<main>/sensors/**`, `AppContainer.kt`, every `*ViewModel*.kt` with its `UiState`, `ui/Messages.kt`, platform code in `commonMain` and `androidMain`, manifests, `MainActivity.kt`, Gradle files |
| `mobile-testing` | `src/mobile/shared/src/*Test/**` |
| `mobile-docs` | `Docs/**`, `src/mobile/README.md`, the mobile parts of the root `README.md`, "Known gaps" below |

An agent edits only what it owns. If it needs a change elsewhere, it says so in its report, naming the file and the change.

## Working together

The main session splits the work, starts the agents and passes information between them. **Run everything in parallel unless one task needs another's result.**

1. **Agree on the contract first.** When a feature needs both UI and backend, the main session writes the new `UiState` fields, ViewModel functions and any repository signatures into both briefs. Then both agents start together.
2. **Run in sequence only for a real dependency**, for example when the contract cannot be known before some backend work is done.
3. **Tests and docs.** Tests can be written from the contract while the code is being written, but the final test run waits for the code. Docs that describe behaviour are finished after the code, because they must match it.
4. **Two agents of the same type** may run in parallel only on separate files. `App.kt`, `AppContainer.kt`, `strings.xml` and `libs.versions.toml` have one writer at a time.
5. **One Gradle run at a time in a checkout.** While others are editing, compile errors in their files are not yours to fix. The main session or `mobile-testing` runs the final checks when all edits are finished.
6. **Bugs.** `mobile-testing` reports a bug, the main session sends it to the owner, the owner fixes it, and `mobile-testing` runs the failed test again.

Agents cannot talk to the user. When something needs permission, the agent stops that part, finishes the rest and returns the question. The main session asks the user.

## Checks

Run from `src/mobile`:

```bash
./gradlew :androidApp:assembleDebug :shared:testAndroidHostTest
```

Both must pass before a code change is called done. Beyond that, **test only what changed**: see `.claude/agents/mobile-testing.md`. **Do not start the emulator without the user's agreement**: it can use up this computer's memory. If something was not run, say so.

## Code style

- Follow the official Kotlin style and the surrounding code. Use the simplest solution that works.
- KDoc and comments explain why, in short and simple English. Do not describe what the code already shows.
- Put versions in `src/mobile/gradle/libs.versions.toml`, never in a build file.

## Known gaps

Remove an entry when it is fixed. Do not fix one as a side effect of another task, except in the lines you are already changing.

- Only `LoginViewModel`, `ExploreViewModel` and `ServerViewModel` have direct tests, and only `ProfileSettingsScreen` has `@Preview` functions.
