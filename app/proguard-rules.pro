# Preserve metadata needed by Kotlin/JVM reflection and useful retracing.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
-keepattributes SourceFile,LineNumberTable

# Allow R8 to optimize access and repackage app classes to reduce package structure.
# Android manifest component references and AndroidX/Google AAR consumer rules are
# recognized by the Android Gradle Plugin and remain authoritative.
-allowaccessmodification
-repackageclasses 'r'
