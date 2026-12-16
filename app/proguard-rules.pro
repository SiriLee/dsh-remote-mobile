# ZXing is resolved through reflection-free APIs, but keep its entry points so
# shrinking never removes decoder implementations used by the scanner.
-keep class com.google.zxing.** { *; }

# WebViewUpgrade relies on reflection and its own annotations. Its AAR does not
# publish consumer keep rules.
-keep class com.norman.webviewup.lib.reflect.** { *; }
-keep @com.norman.webviewup.lib.reflect.annotation.ClassName class * { *; }
-keep @com.norman.webviewup.lib.reflect.annotation.ClassType class * { *; }
-keepclasseswithmembernames class * {
    @com.norman.webviewup.lib.reflect.annotation.Constructor <methods>;
    @com.norman.webviewup.lib.reflect.annotation.Field <methods>;
    @com.norman.webviewup.lib.reflect.annotation.Method <methods>;
    @com.norman.webviewup.lib.reflect.annotation.ParameterName <methods>;
    @com.norman.webviewup.lib.reflect.annotation.ParameterType <methods>;
}
