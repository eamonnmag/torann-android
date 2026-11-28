# Memory

Notes Lumo Code keeps across sessions. Edit freely.

- Decibel Meter Android app uses Kotlin with MVVM architecture, Room database, MPAndroidChart for visualization, and a foreground MonitoringService for audio capture. Build with ./gradlew assembleDebug or Android Studio. Requires RECORD_AUDIO and location permissions. Min SDK 24, target SDK 34.
- Build with no gradlew wrapper: use cached dist at ~/.gradle/wrapper/dists/gradle-8.2-bin/bbg7u40eoinfdyxsxr3z4i7ta/gradle-8.2/bin/gradle assembleDebug
- MapLibre Android SDK 11.0.0: circle-layer props via PropertyFactory.circleRadius(...)+withProperties(), style fromUrl("https://openmaptiles.org/styles/fiord-color/style.json"), replaced archived osmdroid
- 16KB page-size compat check for ELF .so: require PT_LOAD p_align>=16384 AND (p_offset - p_vaddr) % 16384 == 0; vaddr alone need not be 16k-aligned. MapLibre android-sdk 11.8.0 passes.
