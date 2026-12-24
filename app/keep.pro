# Names stay readable in crash reports; only unused code goes.
-dontobfuscate

# Called from C++ or looked up by name, where the shrinker cannot see it.
-keep class com.github.luben.zstd.** { *; }
-keep class androidx.ink.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_digital_ink.** { *; }
-keep class com.tom_roush.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }

# PdfBox can read JPEG 2000 with a library we do not bring along.
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
