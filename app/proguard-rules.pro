-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.auroranet.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.auroranet.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
