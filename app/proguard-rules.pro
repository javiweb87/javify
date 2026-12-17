# Cast lee esta clase por su nombre desde el AndroidManifest (meta-data).
-keep class androidx.media3.cast.DefaultCastOptionsProvider { *; }

# Los servicios, receptores y actividades del manifest ya los protege R8 automáticamente.
# Media3, Coil y DataStore traen sus propias reglas.

# NewPipeExtractor ejecuta JavaScript de YouTube con Rhino, que carga clases por su nombre.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**

# Los mensajes protobuf que usa NewPipeExtractor buscan sus campos por el nombre.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
