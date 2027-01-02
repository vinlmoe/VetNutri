# Cas pratique : la ration de Filou, pas à pas

> **Le cas**
>
> Filou est un Labrador retriever mâle entier de 7 ans. Il pèse 32 kg et sa note d’état corporel (NEC) est de 7/9 : il est en surpoids. L’objectif est une perte de poids progressive avec un aliment hypocalorique du commerce.
>
> Nous allons créer son dossier, enregistrer la consultation, composer la ration, la corriger grâce à l’analyse, puis préparer l’ordonnance.

## Étape 1 — Créer le dossier

> **Objectif :** enregistrer l’identité de Filou.

1.  Dans la liste des animaux, cliquez sur **+** en bas à droite.
2.  Laissez **Dossier : Individu** coché.
3.  Saisissez l’**ID** (par exemple le numéro de dossier de la clinique), le **Nom** et le **Propriétaire**.
4.  Choisissez l’**Espèce** (*Chien*), puis saisissez la **Race**, la **Date de naissance** et le **Sexe**. Seul le nom est obligatoire : s’il manque, ou si la date n’est pas valide, le message s’affiche sous le champ concerné.
5.  Validez avec le bouton coché en bas à droite.

![Le formulaire de création d’un individu.](images/06_creation_individu.png)

*Le formulaire de création d’un individu.*

- **①** **Individu** pour un animal seul, **Troupeau / groupe d’animaux** pour un groupe.
- **②** L’espèce : elle filtre les référentiels et les courbes de croissance proposés.
- **③** La date de naissance, facultative : saisie directe, **Sélectionner une date** ou **Aujourd’hui**.
- **④** Le sexe et le statut reproducteur : **Non précisé** tant qu’il n’est pas choisi.
- **⑤** Le bouton coché enregistre le dossier.

> **Pourquoi ?**
>
> L’espèce est déterminante : elle filtre les référentiels et les courbes de croissance proposés. Le sexe et la date de naissance servent aux courbes de croissance et au calcul de l’âge : sans date de naissance, ces courbes ne peuvent pas être utilisées. Pour un groupe d’animaux, choisissez plutôt **Troupeau** ([Un troupeau](Cas-particuliers.md#un-troupeau)).

> **Attention**
>
> Toutes les espèces ne sont pas au même point. Un avertissement s’affiche sous l’espèce choisie et sur la fiche de l’animal.
>
> - **Prises en charge** : chien et chat, sans mention.
> - **En test** : cheval et lapin. Besoins et calculs sont en place mais encore en vérification ; contrôlez les résultats avant de prescrire.
> - **Expérimentales** : toutes les autres. Besoins, équations ou aliments sont absents ou incomplets.

![L’état de chaque espèce suit son nom dans la liste.](images/52_especes_etat.png)

*L’état de chaque espèce suit son nom dans la liste.*

## Étape 2 — Ouvrir la fiche de l’animal

> **Objectif :** repérer les onglets de travail.

Dans la liste, cliquez sur la ligne de Filou. La fiche s’ouvre sur l’onglet **Identification**.

![La fiche de l’animal.](images/08_fiche_identification.png)

*La fiche de l’animal.*

- **①** Nom, espèce et identifiant de l’animal ouvert.
- **②** **Identification** : les informations saisies à l’étape 1.
- **③** **Consultations** : l’historique des consultations (étape 3).
- **④** **Rations** : composition et analyse des rations (étapes 5 à 7).
- **⑤** **Graphique** et **Graphique des aliments** : suivi du poids et comparaisons ([Graphiques de suivi](Aller-plus-loin-avec-les-rations.md#graphiques-de-suivi)).
- **⑥** **Ordonnance** : documents pour le propriétaire (étape 8).
- **⑦** **Exporter l’animal** et **Partager en ligne** : transmettre le dossier. Plus bas, **Copier vers Word, LaTeX…** ([Valeurs, tableaux et graphiques dans vos documents](Documents-Word-PowerPoint-et-LaTeX.md)).
- **⑧** **Retour** à la liste des animaux.
- **⑨** Modifier ou supprimer le dossier.

## Étape 3 — Saisir la consultation

> **Objectif :** décrire l’état de Filou aujourd’hui.

1.  Ouvrez l’onglet **Consultations**, puis cliquez sur **+** en bas à droite.
2.  Vérifiez la **Date** **①** et saisissez le **Poids** **②** : 32.
3.  Laissez pour l’instant les **Références nutritionnelles** **③** **④** : c’est l’étape 4.
4.  Cliquez dans le champ **Note d’état corporel** **⑤** et choisissez *7/9 — Surpoids*.
5.  Lisez l’**Estimation** du poids idéal **⑥** : 26,67 kg. Si vous la retenez, cliquez sur **Utiliser ce poids** : elle est recopiée dans **Poids idéal (kg)** **⑦**, où vous pouvez aussi saisir votre propre valeur. Pour suivre l’exemple avec les mêmes chiffres, laissez ce champ vide.
6.  Faites défiler et saisissez l’**Objectif** : *Perte de poids progressive*. Ajoutez si besoin des **Mots-clés** (pathologies, contexte) et une observation.

Les champs marqués d’un astérisque (poids et référence générale) sont nécessaires aux calculs. Un champ avec une flèche ouvre une liste : cliquez n’importe où dans le champ.

![Saisie de la consultation (ici après l’étape 4).](images/10_consultation_edition.png)

*Saisie de la consultation (ici après l’étape 4).*

**⑧** Le bouton coché enregistre la consultation (étape 4). **⑨** **Abandonner**, après confirmation, ferme le formulaire sans rien garder.

![Choix de la note d’état corporel sur 9.](images/11_consultation_nec.png)

*Choix de la note d’état corporel sur 9.*

> **Pourquoi ?**
>
> Le poids idéal est le poids sur lequel les besoins sont calculés. Pour un animal en surpoids, calculer les besoins sur le poids actuel reviendrait à entretenir l’excès de poids.
>
> - L’**Estimation** est une suggestion calculée d’après le poids et la NEC ([Comprendre les calculs](Comprendre-les-calculs.md)).
> - Elle n’est utilisée que si vous la retenez avec **Utiliser ce poids**. Tant que le champ **Poids idéal (kg)** est vide, les calculs portent sur le poids actuel, et le formulaire le rappelle.

## Étape 4 — Choisir le référentiel

> **Objectif :** dire à l’application à quels besoins comparer la ration.

1.  Dans le même formulaire, sous le poids, repérez **Références nutritionnelles**.
2.  Cliquez dans le champ **Référence générale** : la liste des référentiels de l’espèce s’ouvre.
3.  Tapez quelques lettres dans la recherche **①** si la liste est longue, puis cliquez sur la ligne voulue **③** : ici *Adulte \>25kg*.
4.  Si une maladie ou un effort particulier est à prendre en compte, cliquez sur **Ajouter une référence complémentaire**. Si le référentiel demande des variables (poids adulte attendu d’un chiot, par exemple), elles apparaissent dessous.
5.  Validez la consultation avec le bouton coché.

![Choix du référentiel général.](images/13_choix_referentiel.png)

*Choix du référentiel général.*

**②** Le nombre de référentiels qui correspondent à la recherche.

> **Pourquoi ?**
>
> Le référentiel contient les besoins (minimum, optimum, maximum) de chaque nutriment pour un type d’animal, ainsi que l’équation du besoin énergétique. C’est la règle à laquelle la ration sera comparée : un mauvais référentiel donne une analyse fausse, même avec une bonne ration. Les **Coefficients d’ajustement énergétique** K1 à K5, repliés plus bas dans le formulaire (un clic les déplie), modulent le besoin énergétique (race, activité habituelle, stérilisation, objectif de poids…).

> **À retenir**
>
> **Rien n’est perdu si une information manque.** L’application affiche **Consultation à compléter** avec la liste de ce qui manque : **Compléter maintenant** revient au formulaire, **Enregistrer, compléter plus tard** garde la saisie. La consultation porte alors la mention **À compléter** dans la liste, et les besoins ne sont pas calculés tant qu’il manque le poids ou la référence générale. Quitter le formulaire par la flèche ou par le menu enregistre aussi.

> **Ce que vous devez voir**
>
> La consultation apparaît dans la liste avec la date, le poids et **Rations : 1**. L’application a créé une première ration vide, la « Ration actuelle ».

## Étape 5 — Composer la ration

> **Objectif :** mettre un aliment dans la ration et fixer sa quantité.

1.  Ouvrez l’onglet **Rations**. Dans le cadre **Aliments de la ration**, cliquez sur **+**.
2.  La liste montre déjà les aliments de l’espèce de l’animal **①** ; **Toutes les espèces** lève ce filtre.
3.  Tapez un nom, une marque ou un ingrédient **②** : ici *satiety*. Affinez si besoin avec les filtres **③** (type, indications, base de données).
4.  Cliquez sur un aliment de la liste **④** : sa fiche s’affiche à droite **⑤** (marque, espèces, indications, ingrédients, composition).
5.  En bas de l’écran, saisissez la **Quantité (g)** **⑥** : 380. L’énergie de la ration avant et après l’ajout s’affiche à côté **⑦**.
6.  Cliquez sur **Ajouter à la ration** **⑨**. **Nouvelle ration** **⑧** crée plutôt une autre ration avec cet aliment.
7.  Ajoutez d’autres aliments de la même façon, ou revenez à la ration avec la flèche en haut à gauche.

![Recherche et ajout d’un aliment.](images/14_ajout_aliment.png)

*Recherche et ajout d’un aliment.*

**Changer une quantité ensuite.** Dans la ration, cliquez sur la quantité, saisissez la nouvelle valeur en grammes et appuyez sur Entrée ; les boutons − et + la modifient par pas. Une valeur tapée est aussi prise en compte quand vous passez à autre chose ; Échap rétablit l’ancienne.

**Retirer un aliment.** La corbeille de sa ligne le retire aussitôt ; **Annuler**, dans le message du bas de l’écran, le remet.

## Étape 6 — Lire l’analyse

> **Objectif :** savoir si la ration couvre les besoins de Filou.

Avec 380 g de l’aliment, l’onglet **Rations** se présente ainsi.

![Analyse de la ration de 380 g.](images/15_ration_avant_ajustement.png)

*Analyse de la ration de 380 g.*

- **①** **Valeurs métaboliques** : poids, poids idéal, poids métabolique, besoin énergétique à l’entretien (BEE, « besoin énergétique standard » dans l’application) et besoin énergétique (BE).
- **②** **Coefficients** K1 à K5 et coefficient d’ajustement. Le crayon les modifie.
- **③** **Bilan énergétique** : énergie apportée, couverture du besoin, K observé et K calculé. **C’est le premier chiffre à regarder.**
- **④** Les rations de la consultation.
- **⑤** Les aliments de la ration sélectionnée et les outils d’ajustement.
- **⑥** Le bandeau **Énergie à 56 % du besoin** : il apparaît quand l’énergie est loin du besoin (moins de 80 % ou plus de 120 %) et propose **Ajuster l’énergie**.
- **⑦** **Apports** : chaque nutriment, exprimé dans l’unité du référentiel (ici « pour 1000 kcal de besoin »).
- **⑧** Unité d’expression, export PDF, nutriments affichés, vue en cartes ou en graphique.
- **⑨** Les nutriments par famille. Une icône d’alerte signale un écart au référentiel.

### Interpréter le résultat

La couverture énergétique n’est que de 56 % : 380 g apportent 971 kcal/j pour un besoin de 1749 kcal/j. Le bandeau le dit, et les **manques** sont affichés en couleur plus pâle tant que l’énergie n’est pas corrigée : la plupart en viennent. Un **excès** garde sa couleur vive, car donner plus de cette ration l’aggraverait. C’est l’inverse quand l’énergie dépasse 120 % du besoin.

> **Pourquoi ?**
>
> Les apports sont rapportés au besoin énergétique de l’animal, et non à l’énergie de la ration ([Comprendre les calculs](Comprendre-les-calculs.md)). Tant que la ration ne couvre pas le besoin énergétique, tous les apports paraissent bas. **Corrigez donc toujours l’énergie en premier**, puis regardez les autres nutriments.

## Étape 7 — Ajuster la ration

> **Objectif :** obtenir une couverture énergétique proche de 100 %.

### L’ajustement rapide

Cliquez sur **Ajuster l’énergie** dans le bandeau. Quand le bandeau n’est pas affiché, utilisez l’icône **Ajustement rapide multi-nutriments** du cadre **Aliments de la ration** (la balance, à gauche du livre et du **+**). Les quantités sont recalculées pour couvrir le besoin énergétique.

![La même ration après ajustement rapide.](images/17_ration_apres_ajustement.png)

*La même ration après ajustement rapide.*

> **Ce que vous devez voir**
>
> **①** La couverture passe à 99 % et le K observé à 0,99. **②** La quantité passe à 675 g. **④** **Annuler** rétablit les quantités précédentes. **③** Le bandeau disparaît ; de petites flèches rouges signalent désormais quelques apports au-dessus de l’optimum maximum (calcium, phosphore, vitamine A).

> **Pourquoi ?**
>
> Un dépassement de l’optimum n’est pas forcément un problème : survolez l’icône pour lire le seuil concerné et jugez-en cliniquement. Pour une perte de poids, l’énergie se règle par le poids idéal et les coefficients K, pas en donnant moins que la ration calculée : sinon, les autres nutriments deviennent insuffisants.

### L’ajustement multi-nutriments

L’icône voisine de la balance ouvre l’outil complet, utile quand la ration associe plusieurs aliments.

![L’ajustement multi-nutriments.](images/16_ajustement_multinutriments.png)

*L’ajustement multi-nutriments.*

- **①** Actions rapides : verrouiller ou déverrouiller toutes les quantités, ajustement automatique, réinitialisation.
- **②** Pour chaque aliment, le **Nutriment cible** qu’il doit couvrir.
- **③** Le cadenas fige la quantité d’un aliment.
- **④** Le niveau visé pour chaque nutriment cible (minimum, optimum…).
- **⑤** La part du besoin énergétique couverte par les aliments complets, quand la ration associe aliment complet et compléments.
- **⑥** **Prévisualiser** sans modifier, **Ajuster**, **Quantité égale (Sanalio)**, ou **Ajustement par contraintes (min/max)**, qui cherche à respecter toutes les bornes du référentiel à la fois.

### Voir la ration en graphique

L’interrupteur **Cartes** / **Bullet** du panneau **Apports** affiche la composition de la ration, l’origine de l’énergie et, pour chaque nutriment, une barre comparée aux seuils du référentiel. **Cliquer pour plus de détails** ouvre le détail d’un nutriment.

![Analyse de la ration en vue graphique.](images/18_analyse_graphique.png)

*Analyse de la ration en vue graphique.*

- **①** L’interrupteur **Cartes** / **Bullet** bascule entre la vue en cartes et cette vue graphique.
- **②** **Composition** : la part de chaque constituant dans la ration, en masse.
- **③** **Origine Énergie** : la part de l’énergie apportée par les protéines, les lipides et l’ENA.
- **④** Pour chaque nutriment, une barre situe l’apport par rapport aux seuils du référentiel.
- **⑤** **Cliquer pour plus de détails** ouvre le détail du nutriment.

## Étape 8 — Préparer l’ordonnance

> **Objectif :** remettre au propriétaire une ration claire et des conseils.

1.  Ouvrez l’onglet **Ordonnance**.
2.  Vérifiez la ou les rations à prescrire **①** : les rations proposées sont cochées d’office, la ration actuelle ne l’est pas. Si aucune ne l’est, le bas de l’écran le signale.
3.  Ajoutez des conseils de la bibliothèque ou rédigez une **Nouvelle section** **②**.
4.  Complétez le compte rendu **③** : anamnèse, examen clinique, facteur nutritionnel clé, texte additionnel.
5.  Utilisez les boutons du bas **④** : **Copier le compte rendu** (pour le coller dans votre logiciel), **Aperçu du compte rendu**, **Prévisualiser l’ordonnance**.

![Préparation de l’ordonnance et du compte rendu.](images/21_ordonnance.png)

*Préparation de l’ordonnance et du compte rendu.*

> **À retenir**
>
> Les coordonnées du praticien qui figurent sur l’ordonnance se saisissent une fois pour toutes dans **Paramètres** \> **Préférences** ([Paramètres](Paramètres.md)).

## Récapitulatif du cas

| **Étape**        | **Où**                     | **Résultat pour Filou**                     |
|:-----------------|:---------------------------|:--------------------------------------------|
| 1\. Dossier      | Liste, **+**               | Labrador mâle, né en 2019                   |
| 3\. Consultation | **Consultations**          | 32 kg, NEC 7/9, poids idéal estimé 26,67 kg |
| 4\. Référentiel  | formulaire de consultation | *Adulte \>25kg*                             |
| 5\. Ration       | **Rations**, **+**         | un aliment hypocalorique, 380 g             |
| 6\. Analyse      | **Rations**                | couverture 56 %, énergie à corriger d’abord |
| 7\. Ajustement   | **Ajuster l’énergie**      | 675 g, couverture 99 %                      |
| 8\. Ordonnance   | **Ordonnance**             | ration cochée, compte rendu, impression     |

## Le contrôle suivant : la consultation de suivi

Quand Filou revient, ne modifiez pas l’ancienne consultation : l’historique des poids et des rations doit rester lisible dans les graphiques. Dans l’onglet **Consultations**, ouvrez le menu **Autres actions** de la dernière consultation.

![Le menu d’une consultation, et une consultation à compléter.](images/41_consultations_menu.png)

*Le menu d’une consultation, et une consultation à compléter.*

- **①** Les trois points ouvrent le menu ; le crayon, au-dessus, modifie la consultation.
- **②** **Consultation de suivi** : une nouvelle consultation à la date du jour, prête pour le contrôle.
- **③** **Dupliquer la consultation** : une copie complète, mesures comprises.
- **④** **Supprimer la consultation**, après confirmation (grisé s’il n’y en a qu’une).
- **⑤** **À compléter** indique ce qui manque pour calculer les besoins, ici le poids.

La consultation de suivi reprend l’objectif, les références, les coefficients et les rations. Les mesures du jour sont vides : il reste à les saisir.

![La consultation de suivi.](images/40_consultation_suivi.png)

*La consultation de suivi.*

**①** Le dernier poids connu et sa date sont rappelés sous le champ. **②** La référence générale est déjà choisie. **③** La note d’état corporel est à évaluer de nouveau.

---

← [Découvrir l'écran principal](Écran-principal.md) · → [Comprendre les calculs](Comprendre-les-calculs.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
