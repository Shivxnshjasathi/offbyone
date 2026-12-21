# Keep Chaquopy Python runtime bridge intact
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**

# Keep Sora Editor + TextMate / Oniguruma regex engine classes accessed reflectively
-keep class io.github.rosemoe.sora.** { *; }
-dontwarn io.github.rosemoe.sora.**
-keep class org.eclipse.tm4e.** { *; }
-dontwarn org.eclipse.tm4e.**
-keep class org.joni.** { *; }
-keep class org.jcodings.** { *; }
-dontwarn org.joni.**
-dontwarn org.jcodings.**

# Keep Navigation 3 route keys and kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class **$$serializer {
    public static final ** INSTANCE;
}
-keepclassmembers class com.example.offbyone.** {
    *** Companion;
}

# Strip verbose debug/verbose Android logs in release builds for lower overhead on low-end devices
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
