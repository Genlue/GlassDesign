# GlassDesign Gallery default ProGuard/R8 rules.
# UniFFI / JNA bindings are kept via :glass-core-ffi consumer rules; keep JNI/JNA structures too.
-keep class com.glassdesign.ffi.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { <fields>; }
-keepclassmembers class * implements com.sun.jna.Callback { <methods>; }
-dontwarn com.sun.jna.**
