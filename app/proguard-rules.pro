# Keep Nothing Glyph SDK classes and AIDL stubs
-keep class com.nothing.ketchum.** { *; }
-keep class com.nothing.thirdparty.** { *; }
-dontwarn com.nothing.**

# Keep FFmpegKit JNI entrypoints
-keep class com.arthenica.ffmpegkit.** { *; }
-dontwarn com.arthenica.ffmpegkit.**
