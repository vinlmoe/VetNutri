# Valeurs, tableaux et graphiques dans vos documents

**Quand l’utiliser ?** Pour un compte rendu, un cours, un mémoire ou un diaporama : le poids, les apports ou un graphique d’une consultation y prennent place sans recopie. Quand la base change, le document se met à jour.

| **Où**                          | **Comment**                                               | **Mise à jour**         |
|:--------------------------------|:----------------------------------------------------------|:------------------------|
| Word, PowerPoint                | onglet **VetNutri** du ruban, une fois le module installé | bouton **Actualiser**   |
| LaTeX                           | quatre commandes, une fois le document relié              | à chaque compilation    |
| Tout autre document, tableur, R | bouton **Copier vers Word, LaTeX…**                       | copie simple, à refaire |
| Version web                     | même bouton                                               | copie simple, à refaire |

> **À retenir**
>
> Tout se passe sur votre ordinateur : rien n’est envoyé sur Internet et rien n’est écrit dans la base. Un document terminé s’ouvre, s’imprime et s’envoie sans VetNutri MP : les valeurs et les images sont dedans. L’outil n’existe pas sur téléphone ni sur tablette.

## Installer les modules

Ils sont livrés avec l’application : il n’y a rien à télécharger. Ouvrez **Paramètres** \> **Documents**.

![Paramètres, section Documents.](images/44_documents_parametres.png)

*Paramètres, section Documents.*

- **①** Section **Documents**.
- **②** **Installer** ou **Retirer** le module de Word et celui de PowerPoint.
- **③** Écrire les fichiers des modules et leur mode d’emploi dans un dossier, pour un autre poste.
- **④** Relier un document LaTeX, une fois par document.
- **⑤** Ouvrir la fenêtre de choix sans passer par un document.

1.  **Word** : cliquez sur **Installer**, puis fermez et rouvrez Word. L’onglet **VetNutri** est dans le ruban.
2.  **PowerPoint** : cliquez sur **Installer**. Puis, une seule fois, dans PowerPoint : **Fichier** \> **Options** \> **Compléments** \> **Gérer** « Compléments PowerPoint » \> **Atteindre** \> **Ajouter**, et choisissez `VetNutri.ppam`. Sur Mac : **Outils** \> **Compléments PowerPoint** \> **+**.
3.  **LaTeX** : **Relier un document .tex…**, puis choisissez votre document.

Les modules se mettent ensuite à jour avec l’application.

## Choisir ce qui va dans le document

La même fenêtre s’ouvre de partout : bouton **Insérer** de Word et de PowerPoint, bouton **Copier vers Word, LaTeX…** de la fiche animal, du graphique du poids et du graphique des aliments, ou **Choisir…** dans les Paramètres. Ouverte depuis une fiche, elle montre déjà l’animal et la consultation affichés.

![La fenêtre de choix, ouverte depuis la fiche de Rex.](images/45_documents_fenetre.png)

*La fenêtre de choix, ouverte depuis la fiche de Rex.*

- **①** L’animal, à chercher par son nom, son dossier, sa race ou son propriétaire.
- **②** La consultation. **Toujours la dernière** fait suivre les nouvelles consultations.
- **③** Ce que vous cherchez : **Graphique**, **Valeur**, **Tableau**, **Groupes** ou **Aliments**.
- **④** Les réglages : type de graphique, nutriments, ration.
- **⑤** La largeur dans le document.
- **⑥** L’aperçu : ce qui part est exactement ce que vous voyez.
- **⑦** **Copier pour :** Word, PowerPoint ou un tableur, LaTeX, ou R. La fenêtre ouverte depuis Word ou PowerPoint a un bouton **Insérer** à la place.
- **⑧** Enregistrer le graphique dans un fichier PNG ou PDF.

Dans un graphique ou un tableau, un apport précédé de ≥ ou un cercle vide est un **minimum** : la teneur d’au moins un aliment est inconnue.

## Dans Word et PowerPoint

L’application doit être ouverte pour insérer ou mettre à jour ; sinon le module propose de l’ouvrir. Le ruban **VetNutri** a trois boutons :

- **Insérer** : ouvre la fenêtre de choix et place le résultat à l’endroit du curseur.
- **Actualiser** : relit la base et met à jour tout ce qui a été inséré.
- **Changer d’animal** : reprend le document pour un autre animal ou une autre consultation : votre compte rendu type sert à tous.

Une valeur que la nouvelle consultation n’a pas devient un tiret, et un bilan la nomme : la valeur d’un autre animal ne reste jamais en place.

> **Attention**
>
> Dans Word, laissez les images « alignées sur le texte » : avec un autre habillage, elles ne sont plus mises à jour. Dans PowerPoint, un texte inséré que vous avez retouché n’est pas remplacé : il est signalé dans une liste « À corriger à la main ».

## Dans un document LaTeX

Une fois le document relié, ajoutez `\usepackage{vetnutri}` au préambule. Puis :

    \vnanimal[2025-06-16]{Rex}
    Rex pèse \vnvaleur{poids}, pour un besoin de \vnvaleur{besoin}.
    \vnfigure[width=10cm]{poids}
    \vntableau{apports}

Sans la date, `\vnanimal{Rex}` prend la dernière consultation. Pour ne pas apprendre les noms, copiez depuis la fenêtre de choix avec **LaTeX** : la commande est prête à coller. L’application ouverte répond pendant la compilation et range les figures dans un dossier `vetnutri` à côté du document. Si elle est fermée, la compilation reprend la dernière lecture : envoyez ce dossier avec le document à un collègue ou sur Overleaf.

## Une courbe de poids avec son objectif

Choisissez le graphique **Suivi du poids**, puis cochez au besoin :

- **Cône de perte ou de prise de poids** : la zone où le poids devrait passer entre deux vitesses, 0,5 et 2 % par semaine au départ. Il part de la pesée de la consultation et s’arrête au poids idéal ; tout se change ;
- **Courbes de croissance** : pour un chien ou un chat dont la date de naissance est connue et qui a été pesé pendant sa croissance. Sinon, la case n’est pas proposée.

![Suivi du poids de Rex : la perte reste dans le cône, du côté le plus lent.](images/46_documents_poids.png)

*Suivi du poids de Rex : la perte reste dans le cône, du côté le plus lent.*

## Comparer des rations par groupes

L’onglet **Groupes** répartit des rations, d’un ou de plusieurs animaux, et compare leurs valeurs avec des boîtes à moustaches : croquettes et rations ménagères, avant et après un changement…

![Deux groupes de trois rations, comparés sur trois valeurs.](images/47_documents_groupes.png)

*Deux groupes de trois rations, comparés sur trois valeurs.*

- **①** Rations de l’animal choisi, ou de **Tous les animaux de la liste**.
- **②** Un clic met la ration dans le groupe choisi ; un second clic l’en retire.
- **③** Les groupes, huit au plus : leur nom se modifie ici.
- **④** Les valeurs à comparer, douze au plus.
- **⑤** La façon d’exprimer les nutriments (pour 1000 kcal, par jour, par kg…).
- **⑥** Le même résultat en tableau : effectif, médiane, quartiles, étendue.

Chaque ration a son point. La boîte va du premier au troisième quartile et le trait est la médiane ; un groupe de moins de trois rations n’a que ses points. La comparaison s’enregistre seule et se retrouve à la prochaine ouverture. Les rations d’un troupeau ne sont pas proposées.

> **Attention**
>
> Ce graphique décrit, il ne démontre pas : aucun test statistique n’est fait. Deux rations d’un même animal ne sont pas indépendantes.

L’onglet **Aliments** reprend de la même façon une analyse du **Graphique des aliments** ([Graphiques de suivi](Aller-plus-loin-avec-les-rations.md#graphiques-de-suivi)) : le bouton **Copier vers Word, LaTeX…** est au-dessus de l’analyse.

---

← [Aller plus loin avec les rations](Aller-plus-loin-avec-les-rations.md) · → [Cas particuliers](Cas-particuliers.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
