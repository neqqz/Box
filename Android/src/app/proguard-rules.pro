# Enable R8 shrinking/optimization while keeping all class, method, and field names readable.
-dontobfuscate

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.google.ai.edge.gallery.data.** { *; }
-keep class com.google.ai.edge.gallery.proto.** { *; }
-keep class com.jegly.offlineLLM.smollm.** { *; }
-keep class com.google.ai.edge.gallery.stablediffusion.** { *; }
-keep class com.google.ai.edge.gallery.whisper.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }

# ML Kit registrars are instantiated reflectively via MlKitComponentDiscoveryService metadata;
# without this rule R8 strips their no-arg <init>() constructors and getClient() throws NPE.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    public java.util.List getComponents();
}
-keep class com.google.firebase.components.** { *; }
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Optional JPEG2000 decoder referenced by pdfbox-android
-dontwarn com.gemalto.jp2.**
