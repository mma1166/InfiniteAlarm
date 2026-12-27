# Room database implementation lookup via reflection
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.infinitealarm.app.data.AlarmDatabase_Impl { *; }
