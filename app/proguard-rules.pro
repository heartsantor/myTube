# NewPipeExtractor runs YouTube's player script in Rhino, which looks classes up by name.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**

# Protobuf messages are read through reflection.
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

# Keeps crash reports readable.
-keepattributes SourceFile,LineNumberTable
