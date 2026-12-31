# VetNutri

VetNutri est une application gratuite de nutrition vétérinaire. Ce dépôt sert à la télécharger, à lire son [guide d'utilisation](guide/README.md) et à consulter le code de ses applications.

## Télécharger

- **Windows et Mac** : [dernière version](https://github.com/vinlmoe/VetNutri/releases/latest)
- **iPhone et iPad** : [App Store](https://apps.apple.com/app/id6751589592)
- **Android** : [Google Play](https://play.google.com/store/apps/details?id=fr.vetbrain.vetnutri_mp)
- **Sans installation** : [version web](https://vetnutri.fr)

## Choisir le fichier

| Fichier | Système |
|---|---|
| `.exe` | Windows, 64 bits |
| `.dmg` | Mac à puce Apple (M1 ou plus récent) |

## Code des applications

Le code de la version 3.4.4 pour Windows, Mac, Linux, Android, iPhone, iPad et le navigateur (Kotlin Multiplatform et Compose). Il ne comprend pas le serveur ; les documents `docs/` et `server/` cités dans les commentaires ne sont pas publiés.

Il faut le JDK 21, plus le SDK Android 37.1 (Android) ou Xcode (iPhone et iPad).

```bash
./gradlew :composeApp:run            # ordinateur
./gradlew :composeApp:assembleDebug  # Android
./gradlew :composeApp:siteWeb        # navigateur, dans composeApp/build/siteWeb
```

iPhone et iPad : ouvrir `iosApp/iosApp.xcodeproj` dans Xcode.

## Licence

Le code est publié pour être consulté. Tous droits réservés.

© Sébastien Lefebvre, VetBrain
