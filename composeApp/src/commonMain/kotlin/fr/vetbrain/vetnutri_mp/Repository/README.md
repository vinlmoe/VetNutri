# Dossier Repository

Accès aux données de l'application : lecture, écriture, cache et conversion entre les entités de la base et le
modèle. Les ViewModels, vues et services n'emploient que ces interfaces, jamais les DAO.

Chaque repository persistant est une interface (`AnimalRepository`, `FoodRepository`,
`ConsultationRepository`, `RecipeRepository`, `ConseilRepository`, `ExamGradingRepository`,
`EquationRepository`, `BiblioRefRepository`,
`ReferenceEvRepositoryInterface`…) dont l'implémentation Room s'appelle `DatabaseXxxRepository`
(fichier à part quand le code est long). Les ViewModels, vues, services et la navigation ne
connaissent que les interfaces ; seuls `App.kt`, `AppContainer.kt`, `AppWithDatabase.kt` (et les
points d'entrée des plateformes : `main.kt` et `LegacyV2Migration.kt` desktop, `MainActivity.kt`
Android, `MainViewController.kt` iOS) construisent les implémentations Room. Une autre implémentation
(client HTTP de la version web, par exemple) se branche alors dans `AppContainer` sans toucher au
reste.

## Règles

- Version web : chaque dépôt est enveloppé dans `EnLigne/DepotsEnLigne.kt`. Une écriture ajoutée à une interface y
  passe par `base.ecrire`, pour partir en un seul envoi (500 lignes au plus).
- Applications installées : `localMain/Repository/DepotsSynchronises.kt` enveloppe les animaux et les consultations.
- Une requête sur une liste d'identifiants passe par `parLots` (900 paramètres SQL au plus).
