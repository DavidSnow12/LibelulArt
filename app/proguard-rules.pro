# ============================================================================
# LibelulArt ProGuard / R8 rules
# ============================================================================

# --- Keep debugging info ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- Kotlin metadata (reflection used by Compose & coroutines) ---
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlin.Metadata { *; }
-keep @kotlin.annotation.Metadata class * { *; }

# --- Jetpack Compose ---
# Keep Compose runtime and foundation classes that R8 may strip
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.compose.ui.platform.** { *; }
# Keep Composable lambdas (state holders, etc.)
-keepclassmembers class **$Companion { *; }
# Keep ViewModel factories and saved state
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keep class * extends androidx.lifecycle.ViewModelProvider$Factory { <init>(...); }

# --- Coroutines ---
-keepclassmembers class kotlinx.coroutines.** { *; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }

# --- JSON reflection (org.json) ---
# Android's org.json uses reflection internally; keep it
-keep class org.json.** { *; }

# --- MediaCodec / MediaMuxer / MediaExtractor ---
# These are Android framework APIs but R8 may strip helper wrappers
-keep class android.media.MediaCodec$BufferInfo { *; }
-keep class android.media.MediaFormat { *; }

# --- Model classes (serialization via JSONObject reflection) ---
-keep class com.animation.libelulart.model.** { *; }
-keep class com.animation.libelulart.export.** { *; }
-keep class com.animation.libelulart.data.** { *; }

# --- GifEncoder (uses reflection for LZW table) ---
-keep class com.animation.libelulart.export.GifEncoder { *; }
-keep class com.animation.libelulart.export.TransparentGifEncoder { *; }

# --- LibelulartPackager (ZIP format validation) ---
-keep class com.animation.libelulart.data.project.LibelulartPackager$PackageImportResult { *; }
-keep class com.animation.libelulart.data.project.LibelulartPackager$PackageExportResult { *; }

# --- Export models (PendingExportRequest etc. must not lose fields) ---
-keepclassmembers class com.animation.libelulart.export.PendingExportRequest { *; }
-keepclassmembers class com.animation.libelulart.export.PreparedExportRequest { *; }
-keepclassmembers class com.animation.libelulart.export.ExportRequest { *; }
-keepclassmembers class com.animation.libelulart.export.AudioMixClip { *; }

# --- Brush presets (JSON import/export) ---
-keepclassmembers class com.animation.libelulart.model.BrushPreset { *; }
-keepclassmembers class com.animation.libelulart.model.BrushSettings { *; }

# --- Test tags (instrumented tests reference them by string) ---
-keep class com.animation.libelulart.ui.UiTestTags { *; }

# --- Robolectric / test helpers (shouldn't be in release but just in case) ---
-dontwarn org.robolectric.**
-dontwarn org.junit.**

# --- AndroidX / Compose warnings ---
-dontwarn androidx.compose.**
-dontwarn android.support.**

# --- Optimization ---
# Don't warn about missing optional APIs
-dontwarn java.lang.management.**
-dontwarn javax.lang.model.**

# Remove logging in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
