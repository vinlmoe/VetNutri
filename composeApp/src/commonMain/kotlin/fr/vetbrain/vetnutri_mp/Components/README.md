# Dossier Components

Briques d'interface communes à tous les écrans (`commonMain`, donc ordinateur, téléphone, tablette et navigateur).
Avant d'écrire un champ, une liste ou un dialogue dans un écran, chercher ici ; un composant utile à deux écrans y vient.

| Besoin | Composant |
| --- | --- |
| Barre du haut | `TopBar`, `TopBarSimple` (titre et retour) |
| Retour du système hors d'une barre | `RetourSysteme` |
| Texte sur une ou plusieurs lignes | `ChampTexte` (seul enrobage d'`OutlinedTextField`), `AppTextField` (icône et erreur) |
| Texte compact, recherche, cellule de tableau | `BasicAppTextField`, `BasicNumberTextField` |
| Nombre | `NumberTextField` (fiche), `BufferedNumberTextField` (reformaté par le modèle), `BasicNumberTextField` (compact) |
| Message d'erreur sous un champ | `ErreurDeChamp` |
| Date | `AppDatePicker` (champ et calendrier), `DialogueDate` (calendrier seul) |
| Choix dans une liste | `ChampChoix` (fiche), `DropdownField` (compact), `ChampListe` (la liste est à l'écran), `BoutonListe` (bouton) |
| Choix multiples | `MultiSelectDropdownField` (inclure, exclure), `MultiSelectionCard` (cases à cocher) |
| Sexe, race, activité, nutriments | `ChampSexe`, `ChampRace`, `ChampActivite`, `NutrientSection` |
| Menu d'un champ, menu « ⋮ » | `MenuListe`, `MenuActions` |
| Question oui ou non | `ConfirmDialog` |
| Dialogue dont le contenu défile | `AppAlertDialog` |
| Formulaire court en dialogue | `DialogueFormulaire`, avec `ChampLigne`, `ChampMotDePasse`, `ChoixUnique` |
| Boutons | `BoutonPrincipal`, `BoutonContour` (secondaire), `BoutonTexte` (discret), `BoutonDeChoix` |
| Carte titrée, menu d'un bouton | `CarteTitree`, `BoutonListe` |
| Attente, résultat d'une action | `AttenteLigne`, `AttenteBarre`, `MessagesEcran`, `CarteMessage`, `TexteErreur` |
| Erreur montrée à l'utilisateur | `UserErrors.report`, affichée par `UserErrorDialog` |
| Panneau sans contenu | `CenteredMessage` (une phrase), `EtatVide` (phrase, explication, premier geste) |
| Icône avec infobulle | `IconButtonWithTooltip`, `IconWithTooltip`, `TooltipArea` |
| Rangées avec retour à la ligne | `FlowRow` |
| Onglets | `OngletsTexte` (titres seuls), `AdaptiveTabRow` |
| Recherche au-dessus d'une liste | `ChampRecherche` |
| Filtre à puce | `PuceFiltre` |
| Référence bibliographique cliquable | `TexteReference`, `TexteAvecLiens`, `BoutonOuvrirReference` |
| Camembert, code QR | `Camembert`, `CodeQrView` |
| Texte mis en forme | `RichTextEditor` |

Les textes affichés passent par `translate`, les couleurs par `VetNutriColors`, les tailles par `AppSizes`.
