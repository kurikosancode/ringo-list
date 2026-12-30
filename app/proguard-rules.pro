# Ringo List — keep kotlinx.serialization generated code.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.ringo.list.**$$serializer { *; }
-keepclassmembers class com.ringo.list.** {
    *** Companion;
}
-keepclasseswithmembers class com.ringo.list.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class **$$serializer { *; }
