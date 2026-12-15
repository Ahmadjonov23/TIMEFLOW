# Preserve WebView JavaScript bridge methods for R8/ProGuard release builds
-keepclassmembers class com.example.TimeFlowBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*
