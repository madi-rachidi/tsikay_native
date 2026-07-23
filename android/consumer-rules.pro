# Règles ProGuard appliquées AUTOMATIQUEMENT à toute app qui consomme le plugin
# (via consumerProguardFiles) — plus besoin de les maintenir dans l'app.

# Android Auto
-keep class androidx.car.app.** { *; }
-keep class yt.mycompany.inforoutemayotte.androidauto.** { *; }

# Détection conduite (receiver BT + worker + repository)
-keep class yt.mycompany.inforoutemayotte.driving.** { *; }

# Firebase utilisé par le code natif du plugin
-keep class com.google.firebase.firestore.** { *; }
-keep class com.google.firebase.auth.** { *; }
