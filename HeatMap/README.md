# HeatMap

## Requirements
- Android Studio
- JDK compatible with the Gradle wrapper
- Android SDK configured

## Firebase setup
This repository does not include `app/google-services.json`.

To enable Firebase features:
1. Obtain the Firebase configuration for this project.
2. Place the file at `app/google-services.json`.
3. Sync Gradle and rebuild.

The Google Services plugin is applied only when this file exists. Without it, the project can compile, but Firebase-dependent features will not be configured at runtime.

## Build
From the repository root, run:

```powershell
.\gradlew.bat clean assembleDebug
```
