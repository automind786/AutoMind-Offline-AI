# JNI methods are looked up by exact class and method names from native code.
-keep class com.automind.offlineai.engine.NativeLlama { *; }
-keep class com.automind.offlineai.engine.NativeGenerationCallback { *; }
-keepclasseswithmembers,includedescriptorclasses class * { native <methods>; }
-keepclassmembers class * implements com.automind.offlineai.engine.NativeGenerationCallback { *; }
