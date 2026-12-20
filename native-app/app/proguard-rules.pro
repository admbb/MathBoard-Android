-keep class androidx.input.motionprediction.** { *; }
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.shaded.protobuf.** { *; }
-keep class com.google.crypto.tink.aead.** { *; }
-keep class com.google.crypto.tink.daead.** { *; }
-keep class com.google.crypto.tink.integration.android.** { *; }
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite { *; }
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Ktor's optional desktop debugger detector is not available on Android.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

-keep class com.mathboard.nativeapp.rust.RustMathCore { *; }
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keepclassmembers class com.mathboard.nativeapp.geo.GeoGebraSidebarController$JsBridge {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class com.mathboard.nativeapp.network.PaddleVlOcrEngine { native <methods>; }
-keep class androidx.ink.nativeloader.** { *; }
-keepclasseswithmembernames class androidx.ink.** {
    native <methods>;
}

# Room instantiates WorkManager's generated database by name before Application.onCreate.
# R8 full mode can retain the class while stripping its reflective constructor.
-keep class androidx.work.impl.WorkDatabase_Impl {
    public <init>();
}
