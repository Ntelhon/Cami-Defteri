# Cami Defteri release rules. Most libraries (Room, Firebase, MapLibre, OkHttp,
# kotlinx.serialization) ship their own consumer rules; these cover the rest.

# Credential Manager finds its Play Services provider by reflection.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# kotlinx.serialization: keep serializers of our @Serializable classes (assets, backups).
-keepclassmembers @kotlinx.serialization.Serializable class com.camidefteri.app.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.camidefteri.app.**$$serializer { *; }

# WorkManager instantiates workers by class name.
-keep class com.camidefteri.app.data.FullSyncWorker { <init>(...); }

# Readable crash stack traces in Play Console.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
