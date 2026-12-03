# The native AirPlay bridge finds these by name over JNI.
-keep class com.mangoscreencast.tv.airplay.AirPlayNative { *; }
-keep interface com.mangoscreencast.tv.airplay.AirPlayCallbacks { *; }
-keep class * implements com.mangoscreencast.tv.airplay.AirPlayCallbacks { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Mango's line to the TV's shell (shell/TvShell.kt): LibADB finds Conscrypt's provider by name, and
# Conscrypt's and SPAKE2's native code find their classes over JNI.
-keep class io.github.muntashirakon.adb.** { *; }
-keep class io.github.muntashirakon.crypto.spake2.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn com.android.org.conscrypt.SSLParametersImpl
-dontwarn org.apache.harmony.xnet.provider.jsse.SSLParametersImpl

# Run in the TV's shell by name (picture/PictureHelper.kt): app_process calls its main.
-keep class com.mangoscreencast.tv.picture.PictureHelper { public static void main(java.lang.String[]); }
