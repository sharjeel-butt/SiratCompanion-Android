# Sirat Companion — R8 rules.
#
# The app performs no reflection beyond Android framework callbacks, so the
# default optimized set is sufficient. Kept intentionally minimal so that a
# future JNI or JSON-binding addition is a one-line change.

-keepattributes *Annotation*, InnerClasses, Signature, Exceptions

# Keep Compose runtime metadata used by tooling and previews.
-dontwarn androidx.compose.**

# Keep widget provider entry points resolved by the system.
-keep class com.siratcompanion.android.widget.** { *; }
