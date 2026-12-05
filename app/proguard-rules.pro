# NaijaPrep R8 / ProGuard rules.
# The app uses org.json (JSONObject/JSONArray) rather than a reflection-based
# serializer, but data classes and Room/AI classes are still kept explicitly so
# shrinking can never strip or rename models or generated code.

# Keep reflection / generic signatures used by Room, JSON and coroutines.
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes Annotation
-keepattributes Exceptions
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Application data models (offline pack, taxonomy, study guides, scores).
-keep class com.example.data.model.** { *; }

# Room entities, DAOs, database and the bundled ALOC pack importer.
-keep class com.example.data.local.** { *; }
-keep class androidx.room.** { *; }

# ALOC + Gemini/OpenRouter request/response builders and exceptions.
-keep class com.example.data.remote.** { *; }
-keep class com.example.data.ai.** { *; }

# Repository façade and WorkManager reminder worker.
-keep class com.example.data.repository.** { *; }
-keep class com.example.data.reminder.** { *; }

# Activity is the launcher; keep it and its Compose entry points.
-keep class com.example.MainActivity { *; }

# Kotlin coroutines / Compose internals that rely on reflection.
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**
-dontwarn androidx.compose.**

# GitHub Releases in-app updater (JSON parsed with org.json, states are enums/data classes).
-keep class com.example.data.update.** { *; }

# okhttp / Retrofit used by the ALOC, AI and update services.
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
