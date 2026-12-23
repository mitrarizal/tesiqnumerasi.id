# =========================================================================
# 1. ATRIBUT INTI JAVA & DEOBFUSCATION CRASH GOOGLE PLAY CONSOLE
# =========================================================================
-keepattributes JavascriptInterface
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# =========================================================================
# 2. PERLINDUNGAN WEBVIEW & @JavascriptInterface
# =========================================================================
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep public class com.tesiqnumerasi.id.MainActivity {
    public *;
}

-keepclassmembers public class com.tesiqnumerasi.id.MainActivity$WebAppAdMobInterface {
    public *;
}

-keepclassmembers class * extends android.webkit.WebViewClient {
    public *;
}

-keepclassmembers class * extends android.webkit.WebChromeClient {
    public *;
}

# =========================================================================
# 3. PERLINDUNGAN LIFECYCLE OBSERVER (APP OPEN AD)
# =========================================================================
-keep public class com.tesiqnumerasi.id.AdManager {
    public *;
}

-keep class * implements androidx.lifecycle.LifecycleObserver {
    <init>(...);
}

-keep class * implements androidx.lifecycle.DefaultLifecycleObserver {
    <init>(...);
}

-keepclassmembers class * implements androidx.lifecycle.LifecycleObserver {
    *;
}

-keepclassmembers class * implements androidx.lifecycle.DefaultLifecycleObserver {
    *;
}

# =========================================================================
# 4. GOOGLE MOBILE ADS SDK & UMP CONSENT SDK
# =========================================================================
-keep public class com.google.android.gms.ads.** {
    public *;
}

-keep public class com.google.ads.** {
    public *;
}

-keep public class com.google.android.ump.** {
    public *;
}

-keep class com.google.android.gms.common.annotation.KeepName
-keep @com.google.android.gms.common.annotation.KeepName class *
-keepclassmembers class * {
    @com.google.android.gms.common.annotation.KeepName *;
}

-dontwarn com.google.android.gms.**
-dontwarn com.google.ads.**
-dontwarn com.google.android.ump.**
