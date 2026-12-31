# View

Écrans Compose. Un écran observe son ViewModel et lui transmet les gestes de l'utilisateur ; il n'appelle ni dépôt ni
service, et un calcul va dans le ViewModel ou dans `Data/`. Les briques communes sont dans `Components/`.

| Dossier ou préfixe | Contenu |
|---|---|
| `Animal*`, `Consultation*`, `Rations*`, `PlanEvolutif*`, `Troupeau*` | Dossier d'un animal ou d'un troupeau |
| `AnalNut/` | Analyse nutritionnelle d'une ration, ajustement des quantités |
| `AnalyseGraphique/`, `AnalyseGraphique*`, `Graph*`, `FoodGraph*`, `HeatMap*` | Graphiques des rations et des aliments |
| `Food*`, `components/` | Aliments : liste, recherche, fiche, recettes |
| `NewReferenceEv*`, `BulkReference*`, `Equation*`, `BiblioRef*`, `ConversionSeuils*` | Référentiels, équations, publications |
| `MultiRation*`, `RationsExploration*` | Exploration multiration |
| `Fabrication*` | Fabrication d'un aliment complet |
| `CrossConsultation*`, `Notation*`, `ExamensEnLigne*` | Analyse croisée et examens |
| `Settings*`, `SettingsComponents/`, `SettingsSections/`, `Startup*`, `BackupRestore*` | Paramètres, démarrage, sauvegardes |
| `ComposantsServeur.kt`, `Administration*`, `MonCompte*`, `MembresEspace*`, `Cas*`, `Acces*`, `FichePartagee*` | Écrans du compte et du serveur |
| `AppWeb.kt` | Entrée de la version web |
