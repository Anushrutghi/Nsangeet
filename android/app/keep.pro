# What the shrinker (R8) can't see by itself. From the rules of NewPipe, the app that the
# YouTube library is made for: https://github.com/TeamNewPipe/NewPipe/blob/dev/app/proguard-rules.pro

# Names stay readable in crash reports, and nothing that is looked up by name goes missing.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*,InnerClasses,EnclosingMethod

# The YouTube library finds its languages by name.
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }

# It runs YouTube's own JavaScript with Rhino, which reaches for its parts by name.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**

# Protobuf reads its fields by name.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }

-dontwarn com.google.re2j.**
-dontwarn org.jspecify.**
-dontwarn okhttp3.internal.platform.**
