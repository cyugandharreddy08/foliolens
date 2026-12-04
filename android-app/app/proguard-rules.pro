# Keep Rust JNI bridge & native callbacks
-keep class com.scanforge.ai.rust.RustBridge { *; }
-keepclassmembers class com.scanforge.ai.rust.RustBridge { *; }

# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.scanforge.ai.rust.**$$serializer { *; }
-keepclassmembers class com.scanforge.ai.rust.** { *** Companion; }
-keepclasseswithmembers class com.scanforge.ai.rust.** { kotlinx.serialization.KSerializer serializer(...); }
