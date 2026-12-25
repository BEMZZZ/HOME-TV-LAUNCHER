# Room entities/DAOs are generated; keep the small public model surface stable.
-keep class com.microtec.tvlauncher.data.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn org.jetbrains.annotations.**
