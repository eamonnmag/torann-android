# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /sdk/tools/proguard/proguard-android.txt

# Keep Room entities
-keep class app.torann.data.** { *; }

# Keep MPAndroidChart classes
-keep class com.github.mikephil.charting.** { *; }

# Keep data classes
-keep class app.torann.data.NoiseMeasurement { *; }
-keep class app.torann.data.LocationWrapper { *; }
-keep class app.torann.data.HourlyStats { *; }
-keep class app.torann.data.DailyStats { *; }

# Kotlin
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn kotlin.**
-keepclassmembers class **$WhenMappings {
    <fields>;
}

# Keep ViewModel
-keep class * extends androidx.lifecycle.ViewModel { *; }
