# KONA Media Downloader - ProGuard / R8 Keep Rules

# --- NewPipe Extractor & Mozilla Rhino JS Engine ---
# Rhino JS engine is invoked dynamically by NewPipeExtractor for YouTube signature deciphering
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**

-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**

-keep class com.grack.nanojson.** { *; }
-dontwarn com.grack.nanojson.**

-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**

# --- App Core Models & Persistence ---
# Preserve serializable data models used by kotlinx.serialization and Room
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
    @kotlinx.serialization.SerialName <fields>;
}
-keep class com.kona.mediadownloader.core.** { *; }
-keep class com.kona.mediadownloader.data.** { *; }
-keepclassmembers class com.kona.mediadownloader.data.** { *; }

# --- Room Database ---
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.**

# --- OkHttp & Okio ---
-keepattributes Signature, InnerClasses, AnnotationDefault, EnclosingMethod
-keepclassmembers class com.squareup.okhttp3.** { *; }
-dontwarn com.squareup.okhttp3.**
-dontwarn okio.**

# --- Jsoup ---
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# --- Media3 / ExoPlayer ---
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# --- WorkManager ---
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.work.**

# --- Android Architecture Components & Coroutines ---
-keepattributes *Annotation*, Signature, InnerClasses, LineNumberTable
-dontwarn kotlinx.coroutines.**
