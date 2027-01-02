# VetNutri

[![Version publiée](https://img.shields.io/github/v/release/vinlmoe/VetNutri?label=version%20publi%C3%A9e&logo=github)](https://github.com/vinlmoe/VetNutri/releases/latest)
[![Téléchargements](https://img.shields.io/github/downloads/vinlmoe/VetNutri/total?label=t%C3%A9l%C3%A9chargements&logo=github)](https://github.com/vinlmoe/VetNutri/releases)
[![Microsoft Store](https://img.shields.io/badge/Microsoft%20Store-Windows-0078D4)](https://apps.microsoft.com/detail/9nwj0hxzppj6)
[![App Store](https://img.shields.io/itunes/v/6751589592?label=App%20Store&logo=apple)](https://apps.apple.com/app/id6751589592)
[![Google Play](https://img.shields.io/badge/Google%20Play-Android-34A853?logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=fr.vetbrain.vetnutri_mp)
[![Version web](https://img.shields.io/badge/web-vetnutri.fr-00777A)](https://vetnutri.fr)
[![Guide d'utilisation](https://img.shields.io/badge/guide-3.4.4-00777A)](guide/README.md)

![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white)
![Compose Multiplatform](https://img.shields.io/badge/Compose-Multiplatform-4285F4?logo=jetpackcompose&logoColor=white)

VetNutri est une application de nutrition vétérinaire gratuite et indépendante. Ce dépôt sert à la télécharger, à lire son [guide d'utilisation](guide/README.md) et à consulter le code de ses applications.

## Télécharger

- **Windows et Mac** : [dernière version](https://github.com/vinlmoe/VetNutri/releases/latest)
- **Windows** : [Microsoft Store](https://apps.microsoft.com/detail/9nwj0hxzppj6)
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
./gradlew :composeApp:desktopTest    # tests (variables JSONBIN_CREATE_KEY et JSONBIN_READ_KEY non vides)
```

iPhone et iPad : ouvrir `iosApp/iosApp.xcodeproj` dans Xcode.

## Licence

Le code est publié pour être consulté. Tous droits réservés.

© Sébastien Lefebvre, VetBrain
