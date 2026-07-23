# tsikay_native

Plugin Flutter portant la **détection de conduite** de l'app Tsikay
(info_route_mayotte) : détection de la connexion **Bluetooth voiture** →
**notification locale native** contextuelle (incidents à proximité / commune).
iOS viendra plus tard (structure déjà en place).

> ⚠️ L'**Android Auto** n'est PAS dans ce plugin : il vit dans l'app
> (`android/.../androidauto/`, branche `develop`), c'est l'implémentation
> officielle et riche (écrans, report vocal, TTS). Le plugin ne porte QUE la
> détection Bluetooth + la notif de rappel conduite.

Le but : que ce code natif vive **hors** du projet FlutterFlow, pour qu'il ne soit
plus jamais écrasé par une régénération/un build cloud, et qu'il parte
correctement lors d'un push GitHub.

## Contenu Android (`android/`)
- **Classes Kotlin** (package conservé `yt.mycompany.inforoutemayotte.*` pour que
  le manifest de l'app continue de matcher) :
  - `driving/` : `BluetoothCarReceiver`, `DrivingDetectionManager`,
    `DrivingNotificationWorker`, `IncidentRepository`, `DrivingPrefs`
  - `androidauto/` : `TsikayCarAppService`, `TsikaySession`, `IncidentListScreen`
- **Manifest** (`src/main/AndroidManifest.xml`) : permissions `BLUETOOTH` +
  `BLUETOOTH_CONNECT` et le `<receiver>` `BluetoothCarReceiver`. Fusionnés
  automatiquement dans l'app par le *manifest merger*.
- **Ressources** : `res/xml/automotive_app_desc.xml`, `res/drawable/ic_stat_driving.xml`.
- **Dépendances Gradle** (`android/build.gradle`) : `androidx.car.app` (+ projected),
  `androidx.work`, `play-services-location`, `firebase-firestore-ktx`, coroutines,
  `androidx.core`, `lifecycle`. → l'app n'a plus besoin de les déclarer.
- **`consumer-rules.pro`** : règles ProGuard appliquées automatiquement à l'app.

## Ce qui reste côté app (info_route_mayotte)
- Le `<service>` Android Auto `.androidauto.TsikayCarAppService` + les meta-data
  `minCarApiLevel` / `com.google.android.gms.car.application` restent déclarés
  dans le manifest de l'app (le cloud FlutterFlow les porte déjà). Le plugin
  fournit la **classe** et la **ressource** correspondantes.
- `MainActivity.kt` reste dans l'app (elle utilise `DrivingPrefs` du plugin).
- Les custom actions Dart (`syncDrivingPrefs`, `flushNativeEvents`,
  `requestDrivingBluetoothPermission`, `reconcileDrivingPermission`) restent dans
  l'app (elles n'utilisent pas de method channel du plugin — juste
  SharedPreferences + permission_handler).

## Brancher le plugin

### En local (déjà fait)
Dans le `pubspec.yaml` de l'app :
```yaml
dependencies:
  tsikay_native:
    path: ../tsikay_native
```

### Sur FlutterFlow (durable — à faire après le push GitHub)
1. Pousser ce dossier sur un repo GitHub (voir ci-dessous).
2. Dans FlutterFlow : **Settings → App Settings → Project Dependencies →
   Custom Pub Dependencies** → ajouter une dépendance **git** :
   ```yaml
   tsikay_native:
     git:
       url: https://github.com/<ton-compte>/tsikay_native.git
       ref: main
   ```
3. Rebuild : FlutterFlow récupère le plugin depuis GitHub → le natif est inclus
   au build, plus aucune resync manuelle.

> ⚠️ Ne PAS garder à la fois la dépendance `path:` (locale) et `git:` (FlutterFlow)
> pour la même build. En local on utilise `path:`, sur FlutterFlow `git:`.

## Push GitHub (première fois)
```bash
cd C:/Users/Armel/Documents/tsikay_native
git init && git add -A && git commit -m "Initial plugin: driving detection + Android Auto"
git branch -M main
git remote add origin https://github.com/<ton-compte>/tsikay_native.git
git push -u origin main
```

## iOS (plus tard)
La structure `ios/` est déjà générée. Le code natif iOS (CarPlay, détection…)
viendra s'y ajouter. Rien à faire pour l'instant.
