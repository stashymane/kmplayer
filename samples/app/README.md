# app

Compose Multiplatform sample (desktop, web, Android) built on `audio-player`.

```sh
./gradlew :samples:app:desktop:run                          # desktop
./gradlew :samples:app:web:wasmJsBrowserDevelopmentRun      # web
./gradlew :samples:app:android:assembleDebug                # Android APK
```

Media assets are located at `samples/data/files` and are packaged by the shared `samples:loader` module
for the CLI sample and every app platform.
