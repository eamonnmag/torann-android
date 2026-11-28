# Quick Start Guide

## Prerequisites

1. **Android Studio**: Download from https://developer.android.com/studio
2. **JDK 17**: Usually included with Android Studio
3. **Android Device or Emulator**: Minimum Android 7.0 (API 24)

## Opening the Project

1. Launch Android Studio
2. Select "Open an Existing Project"
3. Navigate to this project folder (`decibel-meter-android`)
4. Click "OK"
5. Wait for Gradle sync to complete

## Building the App

### Via Android Studio
1. Go to `Build > Make Project` (or press `Cmd+F9` on Mac / `Ctrl+F9` on Windows)
2. Wait for build to complete
3. Check the build output panel for any errors

### Via Command Line
```bash
# From the project root directory
./gradlew assembleDebug
```

The APK will be generated at:
```
app/build/outputs/apk/debug/app-debug.apk
```

## Running on Device

### Physical Device
1. Enable Developer Options on your Android device:
   - Go to Settings > About Phone
   - Tap "Build Number" 7 times
2. Enable USB Debugging:
   - Settings > Developer Options > USB Debugging
3. Connect device via USB
4. In Android Studio, select your device from the device selector
5. Click Run (green play button) or press `Shift+F10`

### Emulator
1. In Android Studio, go to `Tools > Device Manager`
2. Create a new virtual device (recommended: Pixel 6 or similar)
3. Download a system image (API 24 or higher)
4. Launch the emulator
5. Select it from the device selector in Android Studio
6. Click Run

**Note**: Emulators may not have functional microphones. For accurate decibel testing, use a physical device.

## Installing Manually

```bash
# Install debug APK on connected device
adb install app/build/outputs/apk/debug/app-debug.apk

# Or uninstall first if needed
adb uninstall app.torann
adb install app/build/outputs/apk/debug/app-debug.apk
```

## First Time Setup

When you first launch the app:
1. Grant **Microphone Permission** - Required for sound measurement
2. Grant **Location Permission** - Required for tagging measurements with location
3. Tap "Start Monitoring" to begin measuring noise levels

## Testing the App

### Basic Test
1. Start monitoring
2. Speak near the device or play sound
3. Watch the decibel level change in real-time
4. Check that location is being tracked

### Feature Tests
- **Add Note**: Tap "Add Note" and enter text
- **View History**: See all recorded measurements
- **Alert Threshold**: Enable and set a threshold to test alerts
- **Charts**: Observe the line chart updating and pie chart showing daily averages

## Common Issues

### Build Errors

**Problem**: Gradle sync fails
**Solution**: 
- Check internet connection
- Update Android Studio
- Invalidate caches: `File > Invalidate Caches / Restart`

**Problem**: SDK not found
**Solution**:
- Install required SDK versions in SDK Manager
- Update `local.properties` to point to correct SDK location

### Runtime Issues

**Problem**: No sound detected
**Solution**:
- Verify microphone permission is granted
- Check if another app is using the microphone
- Test on physical device (emulators often lack mic support)

**Problem**: Location shows "Unknown"
**Solution**:
- Enable GPS on device
- Grant location permission
- Move outdoors for better GPS signal

**Problem**: App crashes on start
**Solution**:
- Check Logcat for error messages
- Ensure minimum SDK is 24 or higher
- Clear app data and reinstall

## Development Tips

### Hot Reload
Use Instant Run for faster deployment during development:
- Enable in Settings > Build, Execution, Deployment > Instant Run

### Debugging
- Set breakpoints in code
- Use Logcat to view logs: `View > Tool Windows > Logcat`
- Filter by tag: "MonitoringService", "MainActivity"

### Profiling
- Use Android Profiler to monitor CPU, memory, and network usage
- Access via `Profiler` tab

## Next Steps

After getting the app running:
1. Customize decibel thresholds and colors
2. Add data export functionality
3. Implement cloud backup
4. Add sound classification using ML Kit
5. Create home screen widgets

## Support

For issues or questions:
- Check the README.md for detailed documentation
- Review Logcat output for error messages
- Consult Android developer documentation
