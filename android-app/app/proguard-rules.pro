# Room entities and DAO implementations are reached reflectively by Room.
-keep class com.aura.ai.data.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
# Keep source file names for readable crash logs.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
