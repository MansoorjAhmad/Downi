# Chaquopy Python runtime & Java callbacks
-keep class com.chaquo.python.** { *; }
-keep class com.omnidownloader.app.DownloadProgressListener { *; }
-keepclassmembers class * implements com.omnidownloader.app.DownloadProgressListener {
    *;
}

# Room entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *
-dontwarn androidx.room.paging.**

# Entry points & Services (Media3 MediaSessionService, DowniDrop, QS Tile, Tasker)
-keep class com.omnidownloader.app.service.DowniMediaService { *; }
-keep class com.omnidownloader.app.service.DowniDownloadService { *; }
-keep class com.omnidownloader.app.service.DowniTileService { *; }
-keep class com.omnidownloader.app.TaskerGrabReceiver { *; }
-keep class com.omnidownloader.app.ClipboardGrabActivity { *; }
-keep class com.omnidownloader.app.DropActivity { *; }

# Preserve stack trace line numbers
-keepattributes SourceFile,LineNumberTable
