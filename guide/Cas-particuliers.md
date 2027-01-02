# Cas particuliers

## Un troupeau

**Quand l’utiliser ?** Pour raisonner une ration à l’échelle d’un élevage ou d’un groupe : un chenil, une chatterie, un lot d’animaux de rente.

À la création du dossier, choisissez **Troupeau / groupe d’animaux**. Le troupeau n’a pas d’espèce, de race ni de sexe propres : il est décrit par des groupes d’individus (nom, effectif, poids moyen, espèce, race, sexe). Il peut mêler plusieurs espèces ; le référentiel et le K de chaque groupe se choisissent dans chaque consultation.

![Création d’un troupeau de douze individus.](images/07_creation_troupeau.png)

*Création d’un troupeau de douze individus.*

- **①** **Troupeau / groupe d’animaux** est choisi.
- **②** L’effectif total du troupeau, somme des groupes.
- **③** Pour chaque groupe : son nom, le nombre d’individus et leur poids moyen, obligatoire ; la croix retire le groupe.
- **④** L’espèce, obligatoire, la race et le sexe du groupe.
- **⑤** **Ajouter un groupe d’individus** ; un nouveau groupe reprend l’espèce du précédent.
- **⑥** Le bouton coché enregistre le troupeau.

### La consultation

L’**État du troupeau** remplace le poids, la NEC, le référentiel et les K de l’individu. Pour chaque groupe, saisissez l’effectif et le poids moyen à la date de la consultation, la note d’état corporel moyenne, le référentiel (de l’espèce du groupe) et le K du groupe, ainsi que les variables éventuelles des équations du référentiel. Le besoin d’un individu vaut le besoin standard du référentiel multiplié par le K du groupe.

### La ration et son analyse

Les rations d’un troupeau sont saisies en quantités pour tout le troupeau, par jour. L’onglet **Rations** affiche au-dessus des rations le panneau du troupeau.

![La ration d’un troupeau de douze chiens en deux groupes.](images/37_troupeau_rations.png)

*La ration d’un troupeau de douze chiens en deux groupes.*

- **①** **Ajuster la ration au besoin énergétique du troupeau** multiplie toutes les quantités par le facteur affiché (ici $`\times 0{,}988`$) pour que l’énergie apportée égale le besoin du troupeau.
- **②** Ce qui est analysé : **Troupeau entier**, ou un groupe (son nom et son effectif).
- **③** La ration du troupeau par jour, le besoin du troupeau, l’énergie apportée et la couverture (verte de 90 à 110 %, orange jusqu’à 80 et 120 %, rouge au-delà).
- **④** Une ligne par groupe : part de la ration, besoin et énergie d’un individu, couverture, nombre de nutriments hors normes et ration d’un individu.
- **⑤** **Apports au troupeau entier**, nutriment par nutriment.

> **Pourquoi ?**
>
> La ration du troupeau est répartie entre les groupes au prorata de leur besoin énergétique : un individu du groupe $`i`$ reçoit
>
> ```math
> \text{quantité} \times \frac{B_i}{\sum_j n_j\,B_j}
> ```
>
> où $`n_j`$ est l’effectif du groupe $`j`$ et $`B_j`$ le besoin énergétique d’un de ses individus. Dans l’exemple, un adulte de 25 kg reçoit 271,6 g et un senior de 20 kg (K = 0,9) 206,8 g.

**Analyser un groupe.** Cliquez sur la ligne d’un groupe (ou sur sa puce) : la ration affichée devient celle d’un individu de ce groupe, analysée comme celle d’un animal seul, avec le poids, le référentiel et le K du groupe. Cette ration est en lecture seule ; cliquez à nouveau sur la ligne, ou sur **Troupeau entier**, pour revenir à la ration du troupeau et la modifier.

**Le troupeau entier.** Le tableau **Apports au troupeau entier** compare l’apport total par jour à la somme des besoins des individus (effectif × besoin d’un individu, groupe par groupe), pour chaque nutriment : énergie d’abord, puis les nutriments hors normes, puis les autres par ordre alphabétique. **Seulement les nutriments hors normes** réduit la liste. Un astérisque signale une valeur incomplète : la composition d’au moins un aliment ne renseigne pas ce nutriment.

> **Attention**
>
> Une somme conforme peut masquer la carence d’un groupe : un groupe trop nourri compense, dans le total, un groupe qui manque. Regardez toujours la dernière colonne, **Groupes hors normes**, et le nombre d’écarts de chaque groupe dans le tableau du haut.

## L’exploration multiration

**Quand l’utiliser ?** Pour préparer des rations types, par exemple pour toute une gamme de poids, plutôt qu’une ration pour un animal précis.

Ouvrez-la avec l’icône **Exploration multiration** de la barre de la liste des animaux ([figure](Écran-principal.md)).

![Configuration d’une exploration multiration.](images/28_multiration.png)

*Configuration d’une exploration multiration.*

- **①** Le nombre de scénarios à calculer et ce qui empêche encore le calcul.
- **②** **Calculer toutes les rations**, actif une fois la configuration complète.
- **③** Les onglets : **Animaux**, **Ingrédients**, **Options**, **Enregistrées**.
- **④** L’espèce et les référentiels généraux à croiser.
- **⑤** La grille des poids et du coefficient K (de, à, pas) ; faites défiler le panneau pour la voir en entier.

1.  Choisissez l’espèce et cochez un ou plusieurs référentiels généraux.
2.  Définissez la grille : poids (de, à, pas) et coefficient K (de, à, pas). Le nombre de scénarios s’affiche.
3.  Dans l’onglet **Ingrédients**, composez les listes d’aliments sources de protéines, de fibres, de calcium, d’oméga-6, de sel et d’énergie. L’ajustement suit cet ordre.
4.  Cliquez sur **Calculer toutes les rations**. Les résultats s’ouvrent sur trois onglets.

- **Carte** : Une grille poids × K par référentiel : vert si au moins une combinaison d’aliments donne une ration conforme, rouge sinon (le chiffre est le nombre minimal de seuils manqués). Un clic sur une case affiche ses rations à côté de la carte ; **Analyser et éditer cette ration** l’ouvre dans l’analyse habituelle. La liste **Combinaison affichée sur la carte** limite la carte à une seule combinaison.
- **Combinaisons** : Les seuils limitants les plus fréquents (ceux à corriger en priorité), puis le classement des combinaisons selon le nombre de cases où elles sont conformes, avec les plages de poids et de K couvertes. **Voir sur la carte** affiche la carte de cette combinaison.
- **Courbes** : Les doses et les apports d’une combinaison selon le poids ou selon K.

Le panneau de configuration se replie (flèche en haut à droite) pour agrandir les résultats. Sur téléphone, **Configuration** et **Résultats** sont deux onglets. L’onglet **Enregistrées** conserve les configurations nommées ; les résultats sont recalculés à chaque ouverture.

## Fabriquer un aliment complet

**Quand l’utiliser ?** Pour composer un seul produit, donné seul à toute une gamme d’animaux, à partir de matières premières, et voir ce que la chaleur du procédé détruit. C’est un outil **uniquement pédagogique**.

Ouvrez-le avec l’icône **Fabrication d’un aliment** de la barre de la liste des animaux. L’accueil propose quatre types d’aliments (croquettes, humide stérilisé, frais pasteurisé, granulés) : en choisir un commence une fabrication. Les fabrications enregistrées sont en dessous ; en ouvrir une mène à son résultat, déjà calculé.

Le travail suit quatre étapes, en haut de l’écran. Une coche marque une étape complète, l’orange ce qu’il reste à remplir. Elles s’ouvrent dans l’ordre voulu.

![L’étape « Procédé » : une conserve, de l’arrivée des matières au stockage.](images/42_fabrication_procede.png)

*L’étape « Procédé » : une conserve, de l’arrivée des matières au stockage.*

- **①** Les quatre étapes : **Animaux**, **Matières premières**, **Procédé**, **Résultat**.
- **②** La ligne de fabrication. La couleur est celle de la température du produit ; touchez une étape pour la régler.
- **③** Ajouter une étape. À gauche, repartir d’un procédé type.
- **④** Les réglages de l’étape choisie.
- **⑤** Les températures du milieu et du produit suivent chaque réglage.
- **⑥** Passer à la suite ; ici, calculer la formule.

1.  **Animaux** : l’espèce, les référentiels, la grille des poids et de K. L’aliment doit convenir à tous.
2.  **Matières premières** : ajoutez des aliments de la base, avec au besoin une part minimale, maximale ou souhaitée et un prix. **Ajoutée à l’étape** permet d’incorporer une huile ou un prémélange après la cuisson : il échappe alors à la chaleur des étapes précédentes. Choisissez la formule **Proche d’une recette**, **Au moindre coût** ou **Recette fixe**, puis la masse à produire.
3.  **Procédé** : réglez chaque étape sur votre atelier. Le cœur d’un produit épais chauffe avec retard : **D’après l’emballage** l’estime à partir des dimensions de la boîte, de la barquette ou du boudin, de la recette et de ce qui l’entoure (vapeur, eau, air soufflé ou calme) : l’air refroidit bien plus lentement que l’eau ; **Caler sur des mesures** règle l’étape sur les températures que vous avez relevées au cœur (minutes puis C, collées d’un tableur). **Conservation** compte les pertes de vitamines pendant le stockage. **Destruction par la chaleur** donne la perte de chaque nutriment : calculée, ou saisie si vous l’avez mesurée.
4.  **Résultat** : la formule se calcule à l’ouverture, et se recalcule si vous avez changé un réglage.

**Enregistrer**, en haut, garde la fabrication et tous ses réglages.

![Le résultat : la formule, ce qui reste à corriger et ce qu’on en fait.](images/43_fabrication_resultat.png)

*Le résultat : la formule, ce qui reste à corriger et ce qu’on en fait.*

- **①** Les seuils respectés, l’énergie, l’humidité, les protéines et le coût du produit fini.
- **②** **Enregistrer comme aliment…** crée un aliment complet, pertes déduites, utilisable dans une ration. **Exporter l’aliment…** le donne en fichier VetNutri, en tableur ou en fiche imprimable. Le menu contient la fiche de fabrication en CSV.
- **③** Les cinq rubriques, décrites ci-dessous.
- **④** Les parts et les masses à peser.
- **⑤** Les seuils non respectés, puis les avis du calcul.

&nbsp;

- **Fabrication** : Le diagramme : les étapes, les matières qui entrent, l’eau ajoutée ou évaporée, la masse et l’humidité entre deux étapes, la chaleur à fournir ou à retirer (sans les pertes des machines). À côté, les courbes de température, vos relevés et leur écart au calcul, la part conservée de chaque nutriment, et l’effet cumulé d’une stérilisation (F0) ou d’une pasteurisation. Survolez une courbe pour lire les valeurs.
- **Nutriments** : Le produit donné seul, pour chaque poids et chaque K, puis la teneur avant et après fabrication ; un appui montre la perte de chaque étape. Le crayon remplace la perte d’un nutriment par la vôtre et recalcule la formule.
- **Sécurité** : La réduction calculée des principales bactéries au point le plus froid, face aux objectifs du règlement européen. Une lecture pédagogique : elle ne prouve pas qu’un aliment est sûr.
- **Sources** : L’article d’où vient chaque constante, ce qu’il dit et ce qui en a été lu. Une valeur que vous changez n’a plus de source tant que vous n’avez pas cité une référence, à l’étape **Procédé**, dans **Destruction par la chaleur**. **Copier dans ma bibliographie** ajoute ces articles à vos références.

> **Attention**
>
> En boîte, le calcul retrouve la perte de thiamine mesurée dans un essai publié à 7 points près, plutôt en dessous. Les autres pertes sont des ordres de grandeur, surtout pour la vitamine A en conserve et à l’extrusion. Une stérilisation se valide par des mesures de température au point le plus froid du produit, une teneur par un dosage, l’absence d’une bactérie par une analyse. N’utilisez pas ce calcul pour décider de fabriquer, de vendre ou de donner un aliment.

---

← [Valeurs, tableaux et graphiques dans vos documents](Documents-Word-PowerPoint-et-LaTeX.md) · → [Gérer les données](Gérer-les-données.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
