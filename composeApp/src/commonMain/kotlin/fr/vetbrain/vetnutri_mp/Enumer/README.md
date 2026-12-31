# Enumer

Listes de valeurs fixes. Le nom d'une constante ou son code est écrit dans la base, les exports et sur le serveur : le
renommer rend les données existantes illisibles.

- **Nutriments** : `Nutrient` est l'interface commune de `NutrientMain`, `NutrientMin`, `NutrientVitam`, `NutrientLipid`,
  `NutrientOther`, `AAEnum`… ; `NutrientAnalysis` contient les valeurs déduites (rapports, sommes). `NutrientResolver`
  retrouve un nutriment par son étiquette.
- **Aliments** : `FoodKind`, `GroupAlim`, `AlimIndic`, `ContEnum` (forme de mesure).
- **Animaux** : `Espece`, `Sex`, `StadePhysio`, `TypeConsultation`.
- **Référentiels et équations** : `Reflevel` (minimum, optimum, maximum), `UnitReqEnum` (expression d'un seuil),
  `EquationKind`, `VariableKind` (variables des formules).
