# Chiamate dal codice nativo
-keep class ai.onnxruntime.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
# pdfbox: codec opzionali non inclusi
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-keep class com.tom_roush.pdfbox.pdmodel.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }
