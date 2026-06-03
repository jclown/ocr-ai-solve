# Add project specific ProGuard rules here.
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keep public class * extends java.lang.Exception

# Keep Retrofit/Gson models
-keep class com.example.ocraiapp.model.** { *; }
