# Shrink + optimize only: keep names so reflection (Gson, Hilt, JNI, litertlm) keeps working.
-dontobfuscate
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,Exceptions

# JNI: native method owners and classes the native code calls back into.
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keep class com.jegly.offlineLLM.** { *; }
-keep class com.google.ai.edge.gallery.engine.** { *; }

# Gson reflects over app data classes.
-keep class com.google.ai.edge.gallery.data.** { *; }
-keep class com.google.ai.edge.gallery.proto.** { *; }
-keepclassmembers class * { @com.google.gson.annotations.SerializedName <fields>; }

# Protobuf lite generated messages.
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

# On-device runtimes load classes reflectively / from native code.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class org.tensorflow.** { *; }
-dontwarn **
