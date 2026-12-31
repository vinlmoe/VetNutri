# Aller plus loin avec les rations

## Plusieurs rations dans une consultation

Une consultation peut réunir la ration actuelle du propriétaire et une ou plusieurs propositions, pour les comparer.

- **+** du cadre **Rations de la consultation** ajoute une ration ; l’icône voisine reprend une ration d’une consultation précédente.
- Sur chaque ration : ajouter une étape au plan évolutif (transition alimentaire), dupliquer, modifier, supprimer.
- Dans **Aliments de la ration** : enregistrer la ration comme recette, la copier, ouvrir les recettes enregistrées.

## Graphiques de suivi

L’onglet **Graphique** propose quatre vues : **Évolution du poids**, **Répartition énergétique**, **Densité énergétique des rations** et **Nutriments des rations**.

![Évolution du poids et courbes de référence.](images/19_graphique_poids.png)

*Évolution du poids et courbes de référence.*

- **①** La courbe de référence proposée (sexe et classe de poids) ; un clic en choisit une autre.
- **②** L’agrandissement des courbes de croissance et leur export en PDF.
- **③** Afficher ou masquer les courbes de référence.
- **④** Chaque pesée, placée selon l’âge.
- **⑤** **Exporter** : les graphiques des rations en images, avec un document Markdown ou LaTeX qui reprend les aliments de chaque ration.

La vue du poids place chaque pesée en fonction de l’âge. Sous le graphique, l’**Historique des poids** liste les pesées de l’animal ; **+ Poids** en ajoute une, et les champs voisins fixent l’objectif de perte de poids (perte minimale et maximale en % par semaine, poids visé).

> **Pourquoi ?**
>
> La courbe de référence proposée par défaut correspond au sexe de l’animal et à sa classe de poids. Cette classe est fixée, dans l’ordre :
>
> 1.  par le poids adulte attendu, pour un chiot (variable AW de la consultation) ;
> 2.  sinon par le poids idéal, saisi ou estimé d’après la NEC ;
> 3.  sinon par le dernier poids.
>
> Un animal en surpoids n’est ainsi pas classé trop haut. Le bouton au-dessus du graphique permet de choisir une autre courbe.

Dans les vues de rations, chaque ration porte un numéro, repris dans la légende sous le graphique : 1, 2… pour les rations de la première consultation, 101, 102… pour la suivante. Deux options règlent l’affichage :

- **Consultation actuelle uniquement** limite le graphique à la consultation affichée ;
- **Aire des possibilités et sommes** entoure les rations de chaque consultation (orange pour les rations actuelles, bleu pour les propositions) et ajoute leur moyenne pondérée par les coefficients, notée **$`\Sigma`$**. Les numéros des rations ne changent pas.

L’onglet **Graphique des aliments** compare des aliments entre eux : ajoutez-les avec **+** dans la liste de gauche, puis cliquez sur **Voir l’analyse graphique**.

![Sélection d’aliments à comparer.](images/20_graphique_aliments.png)

*Sélection d’aliments à comparer.*

- **①** La recherche et les filtres (type, espèce, base de données, indications).
- **②** Les aliments trouvés ; le **+** d’une ligne ajoute l’aliment à la comparaison.
- **③** **Tout ajouter** et **Tout retirer**.
- **④** Les aliments sélectionnés.
- **⑤** **Voir l’analyse graphique** ouvre les graphiques de comparaison.
- **⑥** **Comparer avec un groupe B** ajoute une seconde sélection : les deux groupes sont comparés par boîtes à moustaches (densité énergétique, protéines…), avec export.

## Transmettre un dossier

Depuis le menu de gauche de la fiche :

- **Exporter l’animal** enregistre le dossier complet (consultations, rations, aliments utilisés) dans un fichier, réimportable sur un autre poste ;
- **Partager en ligne** transmet le dossier par un service en ligne ;
- **Copier vers Word, LaTeX…** en reprend un graphique, un tableau ou une valeur dans un document ([Valeurs, tableaux et graphiques dans vos documents](Documents-Word-PowerPoint-et-LaTeX.md)).

---

← [Comprendre les calculs](Comprendre-les-calculs.md) · → [Valeurs, tableaux et graphiques dans vos documents](Documents-Word-PowerPoint-et-LaTeX.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
