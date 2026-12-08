# Preserve Firestore / Kryo / Room / Kotlin Serialization models
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class com.example.data.remote.model.** { *; }
-keep class com.example.data.remote.model.** { *; }
