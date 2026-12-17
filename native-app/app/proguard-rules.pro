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

-keep class com.mathboard.nativeapp.rust.RustMathCore { *; }
-keepclassmembers class com.mathboard.nativeapp.geo.GeoGebraSidebarController$JsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
