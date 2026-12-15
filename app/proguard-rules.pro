# Keep Android components & custom services
-keep public class * extends android.app.Service
-keep public class * extends android.service.notification.NotificationListenerService

# Keep Media3 / ExoPlayer classes referenced via reflection
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep DataStore & Kotlin coroutines metadata
-keep class androidx.datastore.** { *; }
-dontwarn kotlin.reflect.**

# Keep optional Spotify App Remote SDK if bundled
-keep class com.spotify.** { *; }
-dontwarn com.spotify.**
