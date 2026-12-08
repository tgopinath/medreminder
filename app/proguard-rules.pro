# Room / SQLCipher
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.gopinath.medreminder.**$$serializer { *; }
-keep,includedescriptorclasses class com.gopinath.medreminder.**$$serializer { *; }
-keepclasseswithmembers class com.gopinath.medreminder.** { kotlinx.serialization.KSerializer serializer(...); }
# Firestore maps data classes reflectively in sync DTOs
-keep class com.gopinath.medreminder.sync.dto.** { *; }
