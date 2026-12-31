# Data

Modèles métier et règles qui ne dépendent ni de la base ni de l'écran. Le suffixe `Ev` désigne un modèle de
l'application, par opposition aux entités de `DataBase/`.

- `AnimalEv` porte ses consultations (`ConsultationEv`), leurs rations (`Ration`) et ses poids (`WeightDate`) ; une ration
  porte des `AlimentRation`, chacune citant un `AlimentEv`.
- `ReferenceEv` porte les seuils nutritionnels, `Equation` les formules, `BiblioRef` leurs sources.
- `ApiModels.kt` est le format d'échange (partage en ligne, sauvegardes) et `ApiMappers.kt` ses conversions.
- `JsonStructures.kt` et `JsonSerializers.kt` lisent les fichiers de VetNutri V2 et des premières versions.
- `PoidsChien/` prévoit le poids adulte du chien.

Les noms de champs et les valeurs par défaut des deux formats JSON sont lus par des versions déjà installées et par le
serveur : ne pas les changer.
