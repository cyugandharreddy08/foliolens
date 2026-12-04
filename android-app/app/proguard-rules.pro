# Keep Rust JNI bridge & native callbacks
-keep class com.scanforge.ai.rust.RustBridge { *; }
-keepclassmembers class com.scanforge.ai.rust.RustBridge { *; }

# MediaPipe / AutoValue compile-time annotation processor references
-dontwarn javax.lang.model.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**

# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.scanforge.ai.rust.**$$serializer { *; }
-keepclassmembers class com.scanforge.ai.rust.** { *** Companion; }
-keepclasseswithmembers class com.scanforge.ai.rust.** { kotlinx.serialization.KSerializer serializer(...); }
