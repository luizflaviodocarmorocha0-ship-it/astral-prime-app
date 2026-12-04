# Mantém as classes do app (views usadas em XML e o player) intactas no build release.
-keep class br.com.astralprime.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
