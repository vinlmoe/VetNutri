# ViewModel

Un ViewModel par écran, entre la vue et les dépôts (`Repository/`) ou les services du serveur. Il ne dessine rien et la
vue n'appelle aucun dépôt. Chaque classe dit son rôle dans son commentaire d'en-tête.

| Besoin | Fichier |
|---|---|
| Portée d'un ViewModel (`porteeViewModel`), partage d'un état calculé (`PARTAGE_ECRAN`), écriture dont l'échec est signalé (`lancerEcriture`) | `PorteeViewModel.kt` |
| Écran qui appelle un service du serveur : attente, erreur, session absente | `ServeurViewModel.kt` |
| ViewModel lié à la composition, recréé quand ses clés changent | `RememberViewModel.kt` |

- L'état est exposé en `StateFlow` ; les actions qui durent rendent leur `Job`, que les tests attendent.
- `ViewModel(porteeViewModel(dispatcher))` : la portée est annulée à la fermeture de l'écran et le fil est remplaçable
  en test.
- Une lecture facultative passe par `lireOuNull` (`Utils/AppLog.kt`) : l'échec est journalisé, l'annulation remonte.
- Les fichiers sans `ViewModel` dans leur nom tiennent la partie d'un écran qui se calcule sans état (textes, CSV,
  problèmes à corriger), testable seule.
