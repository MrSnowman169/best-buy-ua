# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class ua.pricefinder.bestbuy.** {
    *** Companion;
}
-keepclasseswithmembers class ua.pricefinder.bestbuy.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# jsoup / okhttp optional deps
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# JS bridge used by the in-app page loader
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
