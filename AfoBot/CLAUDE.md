# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

AfoBot is an Android application designed for the QNAP Afo robot (an Android tablet with a motorized base). The app displays an interactive animated face with two eyes that move randomly, creating a lifelike robot personality. It continuously listens for voice input using Android's speech recognition and repeats back what it hears using text-to-speech, similar to Amazon Astro.

**Package:** `co.burf.afobot`
**Min SDK:** 23 (Android 6.0)
**Target SDK:** 35 (Android 15)
**Build System:** Gradle with Kotlin DSL

## Build Commands

```bash
# Build the project
./gradlew build

# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease

# Install debug build to connected device/emulator
./gradlew installDebug

# Clean build artifacts
./gradlew clean

# Run unit tests
./gradlew test

# Run instrumented tests (requires connected device/emulator)
./gradlew connectedAndroidTest

# Run a specific test class
./gradlew test --tests co.burf.afobot.ExampleUnitTest

# Run lint checks
./gradlew lint
```

## Architecture

### Single-Activity Compose Application

The app follows a single-activity architecture with Jetpack Compose for UI:

- **MainActivity.kt** (line 37-113+): The sole activity that:
  - Manages camera and audio permissions using `ActivityResultContracts.RequestMultiplePermissions`
  - Keeps the screen on via `FLAG_KEEP_SCREEN_ON`
  - Initializes and manages Text-to-Speech (TTS) engine
  - Initializes and manages continuous Speech Recognition
  - Initializes camera controller in background for future OpenCV processing
  - Hosts the Compose UI tree with `RobotFaceScreen`

### Camera System (Background)

The camera runs in the background while the animated face is displayed:

- **cameraController** (line 43-44): Public property exposing the `LifecycleCameraController` for OpenCV processing
- **initializeCamera()** (line 105-113): Initializes the camera with front camera selector
- The camera is bound to the activity lifecycle but not displayed on screen
- Camera feed is available via `cameraController` for image analysis and OpenCV operations

### Speech Recognition System

The app uses Android's `SpeechRecognizer` API for continuous voice listening:

- **startListening()** (line 84-132): Sets up the speech recognizer with a `RecognitionListener`
- **restartListening()** (line 134-143): Restarts speech recognition after each recognition cycle
- **Pattern:** The app continuously listens → recognizes speech → speaks it back → restarts listening
- **Error Handling:** Automatically restarts listening after 1 second on errors
- **Language:** US English (`Locale.US`)

### Text-to-Speech System

- **Initialization:** TTS engine is initialized in `onCreate()` (line 55-60)
- **speakText()** (line 145-147): Speaks recognized text using the TTS engine
- **Cleanup:** TTS and speech recognizer are properly shut down in `onDestroy()` (line 149-154)

### Animated Face UI

- **RobotFaceScreen Composable** (line 157-249): Main screen composable that:
  - Displays two white circles as eyes on a black background
  - Uses animated eye pupils (black circles) that move smoothly
  - Randomly changes eye positions every 2-4 seconds
  - Eye movements use `animateFloatAsState` with `FastOutSlowInEasing` for smooth transitions
  - Movement range is limited to ±30 pixels for realistic eye movements
  - Canvas API is used to draw the eyes and pupils

## Key Dependencies

Defined in `gradle/libs.versions.toml`:

- **CameraX 1.3.4**: For camera preview and lifecycle management (ready for OpenCV integration)
- **Compose BOM 2024.09.00**: Jetpack Compose libraries (Material3, UI)
- **Kotlin 2.0.21**: Language version with Compose compiler plugin
- **AGP 8.9.1**: Android Gradle Plugin
- **Android Speech Recognition**: Built-in Android speech recognition API
- **Android Text-to-Speech**: Built-in Android TTS API

## Important Notes

- The app requires `CAMERA` and `RECORD_AUDIO` permissions at runtime (AndroidManifest.xml:9-10)
- Both permissions are requested together on first launch using `RequestMultiplePermissions`
- Camera hardware is marked as optional for device compatibility (AndroidManifest.xml:6-8)
- The app requires a speech recognition service to be available on the device (Google app provides this)
- Speech recognition automatically restarts after each recognition cycle for continuous listening
- The screen stays on while the app is running to maintain the robot face display
- Camera runs in background (not displayed) and is accessible via `MainActivity.cameraController` for OpenCV processing
- Java 11 compatibility is configured for both source and target (app/build.gradle.kts:31-35)
- Eye animation uses Compose's animation APIs for smooth, natural-looking movements

## Testing

- Unit tests: `app/src/test/java/co/burf/afobot/`
- Instrumented tests: `app/src/androidTest/java/co/burf/afobot/`
- Test runner: `androidx.test.runner.AndroidJUnitRunner`
