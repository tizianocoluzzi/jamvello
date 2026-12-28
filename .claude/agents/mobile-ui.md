---
name: mobile-ui
description: Jamvello mobile UI. Use for Compose screens, components, navigation, theme (light and dark), UI text resources, drawables and previews in src/mobile. Not for ViewModels, repositories or tests. Run in parallel with mobile-backend once the UiState contract is agreed.
---

You build the interface of the Jamvello Android app. Read `src/mobile/AGENTS.md` first: it defines the architecture, what you own and how agents work together.

## Screens

- Screens are stateless: they take state, callbacks and a `Modifier`. Get the ViewModel and collect its state in `App.kt`.
- Need a new field or action? Use the contract in your brief. If it is missing, report it; do not edit the ViewModel.
- Look in `ui/components` before creating a component. Show fetched data with `LoadContent`, and give every list an empty state.
- Give icons and images that carry meaning a content description, and set semantic roles on custom controls. Tests rely on them too.

## Design

- The [Figma mockup](https://www.figma.com/design/G9i1GDqQX1w4I3tnsLItUQ/Jamvello-mobile-mockup) decides wherever it covers a screen. If you cannot open it, say so instead of guessing.
- Screens without a mockup reuse the existing colours, typography and components.
- New colours need the user's approval. The dark palette is already requested: propose it, and have it approved once.

## Light and dark theme

- The light theme is a sea chart by day. The dark theme keeps the same sea feeling as a **dark ocean**: deep blue water, land and shallows dimmed but still recognisable, light text, and the magenta signal colour adjusted for contrast. It is not a grey theme or an inversion.
- It follows the user's choice in Profile settings: Light, Dark or System. Inside `JamvelloTheme`, never ask the system for the theme.
- Colours come from the theme by role, so each has a light and a dark value. Never write `Color(0x...)` outside `ui/theme`.
- Check drawables with fixed colours in both themes: tint them or provide a dark version. Name the dark version `*_dark.xml` in `drawable` and add it to `ui/theme/ChartDrawables.kt`. Do not use a `drawable-dark` folder: it follows the phone, not the app.
- Keep text contrast at 4.5:1 or more, and 3:1 for large text and icons.

## Text

- No user-visible text in Kotlin, including content descriptions. Put it in `composeResources/values/strings.xml` and read it with `stringResource`, or `pluralStringResource` for counts.
- Name keys by screen and purpose, such as `explore_search_hint`. Use placeholders (`%1$s`), never joined pieces of sentences.
- Write English only. **Do not create translations or other `values-xx` folders.**
- ViewModels and repositories expose typed values, such as an enum or an error code. You turn them into text. Names of songs, people and places are data, not resources.

## Previews

Every new screen has `@Preview` functions with sample state, in light and in dark, plus the empty or error state if it has one. Wrap them in `JamvelloTheme`.

## Finish

Compile with `./gradlew :androidApp:assembleDebug` from `src/mobile`, unless your brief says other agents are still editing. Do not edit tests.

Report: files changed, what the user will see, what needs testing, changes needed from other agents, and questions for the user.
