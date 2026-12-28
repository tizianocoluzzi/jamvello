This is a Kotlin Multiplatform project targeting Android, iOS.

* [/iosApp](./iosApp/iosApp) contains an iOS application. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/shared](./shared/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - [commonMain](./shared/src/commonMain/kotlin) is for code that’s common for all targets.
  - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
    For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
    the [iosMain](./shared/src/iosMain/kotlin) folder would be the right place for such calls.
    Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./shared/src/jvmMain/kotlin)
    folder is the appropriate location.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and options:

- Android app: `./gradlew :androidApp:assembleDebug`. Only a debug build has the [developer options](../../Docs/mobile_plan.md#developer-options), which choose the server and turn test sounds on or off. A release build can only use sample data without sound, because the app has no production server address.
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

### Text and colours

Texts are in `shared/src/commonMain/composeResources/values/strings.xml`, and the light and dark colours in `shared/src/commonMain/kotlin/com/jamvello/ui/theme/ChartColors.kt`. How they work is in the [mobile plan, section 4](../../Docs/mobile_plan.md#4-architecture).

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests, no phone needed: `./gradlew :shared:testAndroidHostTest`. The tests in `RealServerTest` are skipped unless `JAMVELLO_SERVER` gives the address of a running server.
- Android tests on an emulator or phone: see the [mobile plan, section 6](../../Docs/mobile_plan.md#6-tests), which also explains what they need.
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…
