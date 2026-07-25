# VideoRecord — Android native screen recorder

Kotlin + Jetpack Compose app using MediaProjection, MediaCodec (H.264), and MediaMuxer.

## Features

- Quality presets: smooth / standard / high / ultra (resolution, fps, bitrate)
- Audio sources: none / microphone / internal (API 29+) / mic+internal mix
- Foreground service with mediaProjection type
- Saves to Movies/ScreenRecords via MediaStore

## Build

```bash
# Use JDK 17+
set JAVA_HOME=D:\DevSoft\Android-Studio\jbr
.\gradlew.bat assembleDebug
```

Install debug APK from `app/build/outputs/apk/debug/`.
