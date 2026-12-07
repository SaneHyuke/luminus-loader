# LUMINUS DSU Loader - R8/ProGuard rules

# Shizuku (AIDL/binder/stub)
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# XZ library
-keep class org.tukaani.xz.** { *; }
-dontwarn org.tukaani.xz.**

# Reflection used for android.os.SystemProperties (framework class, but keep method name usage safe)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep app model/data classes that may be reflected/serialized implicitly
-keep class com.luminus.dsuloader.** { *; }
