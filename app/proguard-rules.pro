-keepattributes *Annotation*, InnerClasses, EnclosingMethod
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class dev.modforge.**$$serializer { *; }
-keepclassmembers class dev.modforge.** {
    *** Companion;
}
-keepclasseswithmembers class dev.modforge.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keepclassmembers class rikka.shizuku.Shizuku { private static *** newProcess(...); }

-keepattributes SourceFile,LineNumberTable
