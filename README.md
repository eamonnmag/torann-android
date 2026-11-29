# Torann | Irish for noise

<img src="store/graphics/icon-512.png" width="96" align="left" hspace="12"/>

A comprehensive Android application for monitoring, recording, and visualizing noise levels with location tagging.

**Live • History • Map** — measure sound wherever you are, review your exposure over time, and see how loud the places in your life really are.

<div align="center">
  <img src="store/graphics/phone/01-live.png" width="220"/>
  <img src="store/graphics/phone/02-note.png" width="220"/>
  <img src="store/graphics/phone/03-hist1.png" width="220"/>
  <img src="store/graphics/phone/04-hist2.png" width="220"/>
  <img src="store/graphics/phone/06-map2.png" width="220"/>
</div>

## Features

### Real-time Monitoring
- Live decibel level display with color-coded gauge
- Peak detection tracking
- Background monitoring via foreground service
- Color indicators based on noise levels:
  - Green: < 50 dB (Quiet)
  - Yellow: 50-70 dB (Moderate)
  - Orange: 70-90 dB (Loud)
  - Red: > 90 dB (Very Loud)

### Data Collection & Tagging
- Automatic timestamp for each measurement
- GPS location tracking with address lookup
- Manual note addition for specific measurements
- Configurable alert thresholds with vibration alerts

### Visualization
- **Real-time Line Chart**: Shows decibel fluctuations over time
- **Daily Statistics Pie Chart**: Compares average noise levels across days
- Historical data viewer with filtering capabilities

### Data Management
- SQLite database for persistent storage
- Export/import capabilities (extensible)
- Clear all data option
- Automatic cleanup of old measurements

## Technical Stack

- **Language**: Kotlin
- **Minimum SDK**: 24 (Android 7.0)
- **Target SDK**: 34 (Android 14)
- **Architecture**: MVVM with LiveData
- **Database**: Room Persistence Library
- **Charts**: MPAndroidChart
- **UI**: ViewBinding with Material Design

## Project Structure

```
app/
├── src/main/
│   ├── java/app/torann/
│   │   ├── data/
│   │   │   ├── NoiseMeasurement.kt       # Data model
│   │   │   ├── NoiseMeasurementDao.kt    # Database DAO
│   │   │   ├── TorannDatabase.kt        # Room database
│   │   │   └── MonitoringService.kt      # Background service
│   │   ├── ui/
│   │   │   ├── MainActivity.kt           # Main UI
│   │   │   └── viewmodel/
│   │   │       └── DecibelViewModel.kt   # ViewModel
│   │   └── utils/
│   │       ├── LocationUtils.kt          # Location helpers
│   │       └── AlertUtils.kt             # Alert/vibration helpers
│   └── res/
│       ├── layout/                       # UI layouts
│       ├── values/                       # Colors, strings, themes
│       └── drawable/                     # Icons
├── build.gradle                          # App-level build config
└── settings.gradle                       # Project settings
```

## Permissions Required

- `RECORD_AUDIO`: Access microphone for sound measurement
- `ACCESS_FINE_LOCATION`: Get precise GPS location
- `ACCESS_COARSE_LOCATION`: Get approximate location
- `FOREGROUND_SERVICE`: Run background monitoring
- `VIBRATE`: Trigger haptic alerts

## Building the App

### Prerequisites
- Android Studio Hedgehog (2023.1.1) or later
- JDK 17
- Android SDK 34

### Build Steps

1. Clone the repository
2. Open in Android Studio
3. Sync Gradle files
4. Build variant: Debug or Release
5. Run on device or emulator (emulator requires virtual microphone support)

```bash
# Command line build
./gradlew assembleDebug
```

### Installation

```bash
# Install on connected device
./gradlew installDebug
```

## Usage Guide

### Starting Monitoring
1. Launch the app
2. Grant required permissions (microphone and location)
3. Tap "Start Monitoring" button
4. The app will begin measuring noise levels in real-time

### Adding Notes
1. While monitoring, tap "Add Note"
2. Enter descriptive text (e.g., "Construction site", "Restaurant")
3. Note is saved with current measurement

### Viewing History
1. Tap "History" button
2. View recent measurements with timestamps and locations
3. Each entry shows decibel level and associated metadata

### Setting Alerts
1. Enable "Alert Threshold" switch
2. Set desired dB threshold (default: 85 dB)
3. App will trigger alerts when exceeded

### Visualizing Data
- **Line Chart**: Real-time noise level graph
- **Pie Chart**: Daily average comparison
- Zoom and scroll through historical data

## Decibel Level Reference

| dB Level | Description | Example |
|----------|-------------|---------|
| 0-30 | Very Quiet | Whisper, library |
| 30-50 | Quiet | Normal conversation |
| 50-70 | Moderate | Office noise, dishwasher |
| 70-90 | Loud | Vacuum cleaner, traffic |
| 90-110 | Very Loud | Motorcycle, power tool |
| 110+ | Dangerous | Siren, rock concert |

## Extending the App

### Adding New Features

1. **Export Data**: Implement CSV/PDF export in `DecibelViewModel`
2. **Geofencing**: Add location-based auto-tagging
3. **Cloud Sync**: Integrate Firebase for backup
4. **Widgets**: Create home screen widget for quick monitoring
5. **Sound Classification**: Use ML Kit to identify noise sources

### Customization

- Modify color thresholds in `MainActivity.updateGaugeColor()`
- Adjust sampling rate in `MonitoringService`
- Change chart styles in `setupLineChart()` and `setupPieChart()`

## Troubleshooting

### No Sound Detected
- Ensure microphone permission is granted
- Check if device has microphone hardware
- Verify no other app is using the microphone

### Location Not Showing
- Enable GPS in device settings
- Grant location permission to app
- Move outdoors for better GPS signal

### App Crashes on Start
- Check Logcat for error messages
- Ensure minimum SDK requirements are met
- Clear app data and reinstall

## License

This project is open source and available for educational purposes.

## Acknowledgements

Built with [Lumo](https://lumo.proton.me), Proton's privacy-first coding agent.
Store graphics and listing copy live under [`store/`](store/).

## Contributing

Contributions are welcome! Please feel free to submit pull requests or open issues for bugs and feature requests.

---

*Built with ❤️ using Kotlin and Android*
