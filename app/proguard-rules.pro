# R8 rules for Gestionando (release builds).
#
# The libraries bring their own rules (libarchive keeps its JNI classes). Add one here only for
# code reached by reflection or JNI.

# Readable stack traces in Play Console crash reports (upload the mapping file with each release).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
