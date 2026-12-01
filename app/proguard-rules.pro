# Awwab keeps no reflection-based libraries yet; defaults are enough.

# WorkManager (pulled in by GeckoView) builds its Room database by class name through reflection, and R8's
# full mode drops the default constructor of a kept class unless it is named. Without this the app crashed
# at start-up in the first release build (androidx.startup -> WorkDatabase).
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# LiteRT (image filter): its native code finds Java classes by name.
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }

# Fortress self-setup: the vendored adb client and the native SPAKE2 pairing library.
-keep class io.github.muntashirakon.** { *; }

# ONNX Runtime (browser music filter): its native code finds these Java classes and fields by name.
-keep class ai.onnxruntime.** { *; }
