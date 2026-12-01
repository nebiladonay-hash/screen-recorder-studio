# Preserve metadata needed by Kotlin/JVM reflection and useful retracing.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
-keepattributes SourceFile,LineNumberTable

# Allow R8 to optimize access and repackage app classes to reduce package structure.
# Android manifest component references and AndroidX/Google AAR consumer rules are
# recognized by the Android Gradle Plugin and remain authoritative.
-allowaccessmodification
-repackageclasses 'r'

# Screen Recorder Studio services are referenced by AndroidManifest.xml and started
# by explicit class intents. Keep their entry points and service callback members.
-keep class com.screenrecorderstudio.app.capture.ScreenCaptureService { *; }
-keep class com.screenrecorderstudio.app.capture.IdleFloatingControlsService { *; }
-keep class com.screenrecorderstudio.app.capture.FacecamOverlayService { *; }
-keep class com.screenrecorderstudio.app.capture.LiveCaptionOverlayService { *; }
-keep class com.screenrecorderstudio.app.media.VerticalExportService { *; }
-keep class com.screenrecorderstudio.app.stream.LiveStreamService { *; }
-keep class com.screenrecorderstudio.app.capture.** { *; }

# Preserve any model fields explicitly annotated for runtime/reflection-based access.
-keepclassmembers,allowoptimization class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}
