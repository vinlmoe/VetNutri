# Gérer les données

## La base d’aliments

**Liste des aliments** (écran principal) affiche toute la base, avec les mêmes filtres que la recherche d’aliments d’une ration. Le crayon modifie un aliment, la corbeille le supprime, **+** en crée un. Un aliment utilisé dans une ration ou une recette ne se supprime pas : l’application dit combien l’utilisent.

![Liste des aliments.](images/22_liste_aliments.png)

*Liste des aliments.*

- **①** La recherche par nom, marque ou ingrédient.
- **②** Les filtres : type, indications, espèce, base de données.
- **③** À droite de chaque ligne, le crayon modifie l’aliment, la corbeille le supprime.
- **④** Le type d’aliment, les espèces et les indications.
- **⑤** **+** crée un aliment.

La fiche d’un aliment a trois onglets : **Informations générales** (nom, marque, gamme, base de données, prix, conditionnement, type), **Composition nutritionnelle** et **Bibliographie**. Enregistrez avec le bouton coché en bas à droite.

![Modification d’un aliment.](images/23_aliment_edition.png)

*Modification d’un aliment.*

- **①** Le bouton coché enregistre les modifications.
- **②** Les trois onglets : **Informations générales**, **Composition nutritionnelle**, **Bibliographie**.
- **③** La base de données d’origine de l’aliment.
- **④** Le type d’aliment : complet ou complémentaire (énergie par l’équation des aliments commerciaux), sinon aliment brut (équation d’Atwater), voir [Comprendre les calculs](Comprendre-les-calculs.md).

> **À retenir**
>
> Une composition incomplète produit des alertes « Informations incomplètes » dans l’analyse. Pour un aliment que vous créez, renseignez au moins l’énergie, les macronutriments, le calcium et le phosphore.

## Les données de calcul

Le bouton **Données de calcul** donne accès aux éléments sur lesquels reposent les calculs. Ils sont livrés avec l’application. Modifiez-les avec prudence : toute modification change les analyses de toutes les consultations qui les utilisent.

| **Onglet**                 | **Contenu**                                                                                                          |
|:---------------------------|:---------------------------------------------------------------------------------------------------------------------|
| **Équations**              | formules du besoin énergétique, du poids métabolique et de la densité énergétique (par exemple `130*BW^0.75`)        |
| **Bibliographie**          | références qui justifient les référentiels et les valeurs des aliments ; un DOI ou une adresse web s’ouvre d’un clic |
| **Systèmes de calcul**     | les référentiels : besoins par espèce, stade ou maladie                                                              |
| **Conseils personnalisés** | bibliothèque de conseils reprise dans l’ordonnance                                                                   |

![Les référentiels nutritionnels (onglet Systèmes de calcul).](images/26_referentiels.png)

*Les référentiels nutritionnels (onglet Systèmes de calcul).*

- **①** Les quatre onglets des données de calcul.
- **②** La recherche d’un référentiel.
- **③** Nom, espèce et stade physiologique du référentiel.
- **④** Une ligne rouge signale un référentiel de maladie ou d’activité, à ajouter en référence complémentaire.
- **⑤** Modifier, dupliquer ou supprimer le référentiel.
- **⑥** **+** crée un référentiel.

Une équation de type **Besoin nutritionnel**, associée à un référentiel dans son onglet **Complémentaires**, calcule un seuil pour chaque animal. Son résultat est la quantité par jour du nutriment ; il remplace l’optimum minimum, ou le minimum d’une référence complémentaire. Une équation de type **Besoin nutritionnel (maximum)** donne de même la quantité par jour à ne pas dépasser, qui remplace le maximum. Elles peuvent citer le poids (`BW`), le poids métabolique (`MW`), le BEE (`BEE`) et les variables saisies dans la consultation, comme le poids adulte (`AW`) ou l’activité du cheval (`ACT`). Exemple pour le calcium, en g : `0.04 * BW`. Une condition s’écrit `if(condition, valeur si vrai, valeur si faux)`, avec `|` pour « ou » et `&` pour « et » : `if(wL==1 | wL==2, 0.9, 1.2)`. S’il manque une variable, le besoin n’est pas calculé : l’analyse nomme ce qu’il faut renseigner et garde, en attendant, le seuil saisi dans le référentiel s’il y en a un.

L’énergie suit la même règle. Si son équation cite une variable non saisie (semaine de gestation ou de lactation, portée, poids adulte, distance), aucune énergie n’est calculée tant qu’elle manque, ni aucun seuil exprimé pour 1000 kcal. L’exploration multiration et la fabrication d’un aliment demandent aussi ces variables quand un référentiel choisi en a besoin.

**Cheval, lapin.** Les référentiels du cheval suivent le NRC (2007), ceux du lapin la FEDIAF (2024), tous en énergie digestible. Pour le cheval, choisissez la fiche du stade, puis renseignez dans la consultation la variable qu’elle demande :

| **Référentiel**         | **À renseigner**                                                                                  |
|:------------------------|:--------------------------------------------------------------------------------------------------|
| Cheval adulte           | l’activité : entretien calme, moyen ou vif, travail léger à très intense, étalon pendant la monte |
| Jument gestante         | la semaine de gestation ; mettez en poids idéal le poids de la jument non gestante                |
| Jument allaitante       | la semaine de lactation                                                                           |
| Poulain et jeune cheval | le poids adulte attendu ; l’âge se déduit du poids du jour                                        |

**Fourrages et matières premières.** La base a 106 foins, fourrages verts, pailles, grains et coproduits pour le cheval et le lapin, tirés de Feedipedia (INRAE, CIRAD, AFZ et FAO) ; dans la recherche d’aliments, choisissez la base **Feedipedia**, ou le type **Fourrage** ou **Matière première**. Ce sont des moyennes : l’analyse de votre foin, humidité comprise, reste préférable. Le foin de prairie (hors deux produits du commerce), le ray-grass et les granulés pour lapin sont à saisir.

**Aliments du commerce pour chevaux.** La base a 193 aliments et compléments des marques Horse Up, Dynavena, Lambey, Certivet et Dodson & Horrell, saisis d’après leurs fiches de décembre 2026. Tapez la marque dans la recherche d’aliments. **Ouvrir la fiche**, dans la loupe d’un aliment de la ration ou dans sa fiche, mène à la page du produit (à la page d’accueil pour Dodson & Horrell ; rien pour Dynavena, dont le site n’admet pas de lien sans accord) ; toute adresse que vous écrivez dans la composition d’un aliment s’ouvre de la même façon. Une formule change : comparez avec l’étiquette. Une humidité estimée est signalée dans la composition de l’aliment. Quand la fiche ne donne pas l’amidon, l’analyse compte l’ENA, donc trop. Les oligoéléments ne sont pas affichés d’office : cochez-les dans les Paramètres pour voir le cuivre, le zinc ou le sélénium.

**Part de fourrage.** C’est un rapport, comme Ca/P : le pourcentage des fourrages dans la matière sèche de la ration. Seuls comptent les aliments de type **Fourrage** : choisissez ce type quand vous saisissez un foin. Pour en faire un besoin, ajoutez dans votre référentiel un seuil sur **Fourrage (% MS)**, par exemple 50 en minimum. L’ajustement automatique de la ration ne tient pas compte de cette part ni de la matière sèche de fourrage.

**Fourrage et amidon du cheval adulte.** Les référentiels de l’adulte et de la jument portent deux équations, tirées du consensus européen de 2015 sur les ulcères de l’estomac : au moins 15 g de matière sèche de fourrage par kg de poids et par jour (`15*BW`), au plus 2 g d’amidon (`2*BW`). Le même texte limite l’amidon à 1 g par kg de poids et par *repas* : l’application ne compte pas les repas, c’est à vous d’y veiller. Le poulain n’a pas ces deux seuils. Quand l’amidon d’un aliment n’est pas connu, une troisième équation le compte comme l’ENA, donc trop haut, et à 3 % de la matière sèche pour un fourrage. Si vous connaissez l’amidon de votre aliment, saisissez-le : la valeur saisie compte seule. Ces équations se dupliquent, se modifient et se retirent du référentiel comme les autres.

**Si vous avez déjà choisi les nutriments affichés pour le cheval**, cochez **Amidon** et **Matière sèche de fourrage** dans les Paramètres pour voir ces seuils.

**Seuils par kg de matière sèche.** Un seuil peut aussi s’exprimer par kg de matière sèche de la ration, comme les oligoéléments du cheval. L’humidité de chaque aliment de la ration doit alors être connue ; sinon le seuil n’est pas jugé, et l’écran nomme l’aliment en cause. Dans un référentiel, **Changer l’unité des seuils…** réécrit les seuils dans une autre unité, pour un adulte à l’entretien qui mange exactement son besoin d’énergie. Un aperçu montre chaque valeur avant et après.

![Les équations.](images/24_equations.png)

*Les équations.*

![La bibliographie.](images/25_bibliographie.png)

*La bibliographie.*

![La bibliothèque de conseils.](images/27_conseils.png)

*La bibliothèque de conseils.*

Un conseil désactivé reste dans la bibliothèque, grisé, et n’est plus proposé dans les ordonnances. La case **Actif** de sa fiche le réactive.

---

← [Cas particuliers](Cas-particuliers.md) · → [Paramètres](Paramètres.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
