# ZXing is resolved through reflection-free APIs, but keep its entry points so
# shrinking never removes decoder implementations used by the scanner.
-keep class com.google.zxing.** { *; }
