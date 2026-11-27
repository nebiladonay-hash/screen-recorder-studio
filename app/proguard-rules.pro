# Keep metadata used by runtime annotations, generic signatures and reflection.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault

# Services are instantiated by Android from the manifest.
-keep class com.screenrecorderstudio.app.capture.ScreenCaptureService { *; }
-keep class com.screenrecorderstudio.app.media.VerticalExportService { *; }

# Preserve the app-side capture bridge that coordinates MediaProjection, MediaCodec,
# MediaFormat, MediaMuxer and Surface. Android framework classes themselves are supplied
# by the platform and are not part of the app's R8 program input.
-keep class com.screenrecorderstudio.app.capture.ScreenCaptureEngine { *; }

# Google Mobile Ads and UMP SDK entry points. Their AAR consumer rules are also applied.
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.android.ump.** { *; }

# Room support for generated database, DAO and entity implementations if Room is enabled.
-keep class androidx.room.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
