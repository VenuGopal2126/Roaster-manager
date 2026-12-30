# My Shift — Offline Shift Roster & Reminder App (Phase 1)

This folder is a ready-to-open **Android Studio** project for **Phase 1: Setup & Dependencies**.

## How to Open in Android Studio

1. Open **Android Studio**.
2. Click **Open** (or **File → Open**).
3. Select this folder: `MyShift` (the folder containing `settings.gradle.kts` and `app/`).
4. Click **OK** and wait for Android Studio to download Gradle and sync dependencies (2–5 minutes on first open).
   - If Android Studio asks to **Trust Project**, click **Trust Project**.
   - If Android Studio asks to generate/update Gradle Wrapper files, allow it.
5. Select an **Android Emulator (API 26+)** or connect your physical Android phone with **USB Debugging** enabled.
6. Click the green **Run (`▶`)** button.

## Expected Phase 1 Screen

The app launches **100% offline** (no `INTERNET` permission in `AndroidManifest.xml`) and displays:
- **My Shift**
- **Phase 1 Setup Complete • Offline Ready**
- Today's date
- List of configured libraries
- All 9 default shift labels (`M`, `A`, `N`, `G/S`, `W/O`, `C/O`, `S/L`, `LOP`, `H`)

## Note for Older Android Studio Versions (AGP 8.x)

This project uses **AGP 9.0.1** (built-in Kotlin support) and **Gradle 9.1.0**.
If your installed Android Studio uses AGP 8.x and shows a plugin or Gradle error:
- Update Android Studio, **or**
- Keep the `agp`, `kotlin`, and `gradle-wrapper.properties` versions your Android Studio generates when creating a new Empty Activity project, and paste the `app/src/main/` files + library entries from `gradle/libs.versions.toml` and `app/build.gradle.kts`.
