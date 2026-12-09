# Enable R8 shrinking/optimization while keeping all class, method, and field names readable.
-dontobfuscate

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.google.ai.edge.gallery.data.** { *; }
-keep class com.google.ai.edge.gallery.proto.** { *; }
-keep class com.jegly.offlineLLM.smollm.** { *; }
-keep class com.google.ai.edge.gallery.stablediffusion.** { *; }
-keep class com.google.ai.edge.gallery.whisper.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Optional JPEG2000 decoder referenced by pdfbox-android
-dontwarn com.gemalto.jp2.**
