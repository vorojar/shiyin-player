# Keep app classes
-keep class com.fujimusic.player.** { *; }

# Keep Media3 / ExoPlayer reflection hooks
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Kotlin coroutines & Compose
-dontwarn kotlinx.coroutines.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
