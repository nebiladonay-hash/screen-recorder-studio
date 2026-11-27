# Keep the metadata used by annotations, generic signatures and reflective serializers.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation

# Android instantiates declared services through the manifest.
-keep class com.screenrecorderstudio.app.capture.ScreenCaptureService { *; }
-keep class com.screenrecorderstudio.app.media.VerticalExportService { *; }

# MediaProjection, MediaCodec, MediaMuxer and related APIs are Android framework
# classes; R8 does not shrink the platform implementation. Do not broadly keep
# androidx.media3: its AAR consumer rules are authoritative for Media3 internals.

# Optional SDK integration rules. These have no effect until the matching
# dependencies are added; retain SDK reflection entry points if enabled later.
-keep class com.google.android.gms.ads.** { *; }
-keep class androidx.room.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }

# Preserve runtime-visible annotations used by Room and common reflection APIs.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault

# Google Mobile Ads and UMP ship their own consumer rules; retain only their public
# SDK entry points used from app code and do not strip consent callback metadata.
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.android.ump.** { *; }
