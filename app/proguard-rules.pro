# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Keep classifier data classes (used for local persistence + potential future JSON export)
-keep class com.salva.ivy.classifier.** { *; }
-keep class com.salva.ivy.data.db.** { *; }
