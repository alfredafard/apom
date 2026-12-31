# Keep readable stack traces for release crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Kotlinx Serialization models & serializers
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.apom.music.core.model.** { *; }
-keepclassmembers class com.apom.music.** {
    *** Companion;
}
-keepclasseswithmembers class com.apom.music.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room databases & entities (DAOs are handled by Room consumer rules)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }

# Keep WorkManager / HiltWorker
-keep class com.apom.music.core.downloader.TrackDownloadWorker {
    public <init>(...);
    *;
}

# Keep Ktor engine discovery (ServiceLoader) & OkHttp cleanly
-keep class io.ktor.client.engine.okhttp.** { *; }
-keep class io.ktor.serialization.kotlinx.json.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep AndroidX Media3 / Coil safe warnings
-dontwarn androidx.media3.**
-dontwarn coil.**
