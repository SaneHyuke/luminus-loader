# LUMINUS DSU Loader

**Desenvolvedor:** Sane Hyuke

This is a clean Android application project. Its Kotlin and Android implementation is being written independently; the existing DSU-Sideloader application source is not copied into this project.

## Technical basis

- Android Open Source Project documentation for Dynamic System Updates: https://source.android.com/docs/core/ota/dynamic-system-updates
- AOSP Settings DSU Loader behavior and DynamicSystemInstallationService are consulted as platform references.
- The app is planned around separate image validation, preparation, install-backend, progress, and recovery components.

The platform `DynamicSystemClient` is a hidden/System API and its install entry points require `INSTALL_DYNAMIC_SYSTEM`, so an ordinary third-party APK cannot rely on that API directly. The AOSP flow uses a system frontend or an ADB shell command. The new app will keep ADB, Shizuku, root, and Magisk as separate execution adapters rather than assuming the permission is available to the app.

## Independent implementation plan

1. Inspect local GSI images and DSU ZIP packages, validating partition names before extraction.
2. Prepare images in app-owned external storage so the shell execution modes can read them.
3. Run a generated DSU command through ADB, Shizuku, or root and stream progress into the app.
4. Add the optional Magisk system mode and its installer module after the basic modes work.
5. Add session controls, diagnostics, and recovery actions against AOSP DSU behavior.

## Build

Requires JDK 17 or newer and Android SDK Platform 37 / Build Tools 37.0.0.

```sh
./gradlew assembleDebug
```

The app includes an original LUMINUS visual identity with an Android adaptive launcher icon, a Portuguese home screen, image status, ADB setup steps, and a command panel. The first preparation flow validates raw and gzip images, places them in app-specific external storage, and generates the ADB command documented by AOSP. The command can be copied from the screen. ZIP package preparation and direct Shizuku, root, and Magisk execution are still planned.

## Releases

In GitHub Actions, run **Build and publish release** and enter a version such as `1.0.0`. The workflow builds a debug APK, creates the matching `v1.0.0` tag, and publishes a GitHub Release with generated notes. This APK is debug-signed, not a production-signed store build.
