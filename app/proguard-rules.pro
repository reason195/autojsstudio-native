# kotlinx.serialization keeps generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class autojs6.mobile.studio.**$$serializer { *; }
-keepclassmembers class autojs6.mobile.studio.** {
    *** Companion;
}
-keepclasseswithmembers class autojs6.mobile.studio.** {
    kotlinx.serialization.KSerializer serializer(...);
}
