# Utils

Fonctions communes à toute l'application. Avant d'en écrire une, chercher ici : il n'y en a qu'une par besoin.

| Besoin | Fichier |
|---|---|
| Instant et date du jour, date affichée ou saisie | `TimeUtils.kt`, `FormatDate.kt` (`enTexte`, `lireDate`, `dateHeureLisible`) |
| Nombre écrit ou lu | `NumberUtils.kt`, `TextUtils.kt`, `DecimalInputUtils.kt` (`enNombre`, `parsePositiveDecimal`) |
| Recherche de texte, accents | `Recherche.kt` |
| Texte écrit dans du HTML | `Html.kt` (`echapperHtml`) |
| Cellule de CSV | `Csv.kt` |
| Identifiant, empreinte, preuve de travail | `UUIDGen.kt`, `CryptoUtils.kt`, `PreuveDeTravail.kt` |
| Journal, erreur montrée à l'utilisateur | `AppLog.kt` (et `rethrowIfCancellation`), `UserErrors.kt` |
| Fils d'exécution | `Dispatchers.kt` (remplaçables dans les tests) |
| Préférences du poste | `PreferencesStorage.kt` |
| Presse-papiers, partage, QR code, adresse à ouvrir | `Clipboard.kt`, `Share.kt`, `CodeQr.kt`, `PlatformUrlOpener.kt` |
| Formules des équations | `EquationEvaluator.kt`, `ExpressionEvaluator.kt`, `VariablesEquation.kt`, `VariablesEnergie.kt` |
| Fichiers de VetNutri V2 | `ImportUtils.kt`, `LecteurReferentielsV2.kt`, `LegacyV2Mappings.kt`, `RaceCodeMapper.kt` |
| Export JSON, anonymisation | `ExportJsonConfig.kt`, `JsonStreamUtils.kt`, `AnonymizationUtils.kt` |
| Versions de l'application et des données intégrées | `Versions.kt`, `UpdateChecker.kt`, `DatabaseVersionManager.kt` |
