# Keep rules for the release and benchmark builds. R8 runs in full mode.
# Libraries (Room, Lottie, Media3, Tink, SQLCipher, coroutines, DataStore) ship their own consumer
# rules. Only what the app itself needs on top of those is listed here.

# Debug-level logging is removed from release. The three levels below never carry ride data in any
# case; this makes sure nothing added later can leak at runtime.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Crash traces stay readable in a bug report without exposing source names beyond the class.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
