# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is an Android project using Jetpack Compose with Kotlin, named "Android-onnx". The project appears to be set up for ONNX (Open Neural Network Exchange) model integration on Android, though currently contains only a basic "Hello Android" template app.

## Build System

### Gradle Configuration
- Uses Kotlin DSL (`.gradle.kts` files)
- Android Gradle Plugin 8.9.1
- Kotlin 2.0.0
- Minimum SDK: 35, Target SDK: 36
- Java 11 compatibility

### Key Build Files
- `build.gradle.kts` - Root build configuration
- `app/build.gradle.kts` - Application-specific build configuration
- `settings.gradle.kts` - Project settings
- `gradle/libs.versions.toml` - Centralized dependency version management

## Development Commands

### Build and Run
```bash
# Build the project
./gradlew build

# Clean build
./gradlew clean

# Assemble debug APK
./gradlew assembleDebug

# Assemble release APK
./gradlew assembleRelease

# Install to device/emulator
./gradlew installDebug
```

### Testing
```bash
# Run unit tests
./gradlew test

# Run instrumented tests
./gradlew connectedAndroidTest

# Run all tests
./gradlew check
```

### Code Quality
```bash
# Lint check
./gradlew lint

# Lint and fix
./gradlew lintFix
```

## Project Structure

```
app/
├── src/
│   ├── main/
│   │   ├── java/com/andaoai/android_onnx/
│   │   │   ├── MainActivity.kt          # Main activity with Compose UI
│   │   │   └── ui/theme/                # Material3 theme configuration
│   │   │       ├── Color.kt             # Color definitions
│   │   │       ├── Theme.kt             # Theme composable
│   │   │       └── Type.kt             # Typography styles
│   │   ├── res/                         # Android resources
│   │   │   ├── drawable/               # Vector drawables and XML graphics
│   │   │   ├── mipmap-*/               # App icons for different densities
│   │   │   ├── values/                 # Strings, colors, dimensions
│   │   │   └── xml/                    # Configuration files
│   │   └── AndroidManifest.xml         # App manifest
│   ├── test/                           # Unit tests
│   └── androidTest/                    # Instrumented tests
└── build.gradle.kts                    # App-level build configuration
```

## Architecture

### Current Architecture
- **UI Layer**: Jetpack Compose with Material3
- **MainActivity**: Single activity architecture with edge-to-edge display
- **Theme**: Supports both light/dark themes with dynamic colors (Android 12+)
- **Package Structure**: `com.andaoai.android_onnx`

### Key Components
- `MainActivity.kt`: Main entry point with Compose UI setup
- `AndroidonnxTheme`: Material3 theme configuration with dynamic color support
- `Greeting`: Sample composable function demonstrating basic UI

## Dependencies

### Core Dependencies
- AndroidX Core KTX
- AndroidX Lifecycle Runtime KTX
- AndroidX Activity Compose
- Jetpack Compose BOM (2024.04.01)
- Material3 components

### Testing Dependencies
- JUnit 4 for unit tests
- AndroidX Test Runner and Espresso for instrumented tests
- Compose testing utilities

## Development Environment

### Required SDK
- Android SDK API level 36
- JDK 18.0.1.1 (configured at D:\Java\jdk-18.0.1.1)

### Environment Variables
- JAVA_HOME: D:\Java\jdk-18.0.1.1
- PATH: D:\Java\jdk-18.0.1.1\bin;${env:PATH}

### Android Studio Integration
- The project is configured for Android Studio
- Includes `.idea/` directory for IDE settings
- `.vscode/` directory for VS Code support

## Testing

### Unit Tests
- Located in `app/src/test/java/`
- Uses JUnit 4 framework
- Example test provided in `ExampleUnitTest.kt`

### Instrumented Tests
- Located in `app/src/androidTest/java/`
- Uses AndroidX testing framework
- Example test provided in `ExampleInstrumentedTest.kt`

## Notes

- Currently uses a template "Hello Android" app structure
- The project name suggests ONNX integration capability but no ONNX-specific code is present yet
- Uses modern Android development practices with Compose and Material3
- Supports dynamic theming on Android 12+ devices
- Single-module project structure with potential for expansion