# Keep universalchardet: its charset recognizers are used for GB18030/GBK and
# UTF-8 encoding detection. Keep the whole package to avoid R8 stripping or
# renaming detector classes needed at runtime.
-keep class org.mozilla.universalchardet.** { *; }

# Keep the reflective constructors used by AndroidViewModelFactory
# (AndroidX also ships these rules; declared explicitly for release safety).
-keepclassmembers,allowobfuscation class * extends androidx.lifecycle.ViewModel {
    <init>();
}
-keepclassmembers,allowobfuscation class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}
