# Paramètres

La roue dentée de l’écran principal ouvre les paramètres, en sept sections rangées en deux groupes, **Application** et **Données**. Elles sont à gauche sur un grand écran ; sur téléphone, touchez le nom de la section ouverte pour voir les autres.

| **Section**                   | **À quoi elle sert**                                                                                                                                                                                          |
|:------------------------------|:--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Interface**                 | langue (français, anglais, chinois) et taille de l’interface (50 à 200 %)                                                                                                                                     |
| **Préférences**               | coordonnées du praticien pour l’ordonnance ; unité d’expression des besoins par espèce                                                                                                                        |
| **Import/Export**             | échanges de données (animaux, aliments, recettes, équations, références, conseils) ; aliments en CSV compatible Excel ; reprise de VetNutri 1 et 2                                                            |
| **Recettes**                  | recettes enregistrées depuis les rations                                                                                                                                                                      |
| **Administration**            | réimport des données initiales, sauvegardes, maintenance                                                                                                                                                      |
| **Compte et synchronisation** | serveur, connexion, espace, état de la synchronisation, conflits, envois refusés, propositions, données d’anciens espaces                                                                                     |
| **Documents**                 | modules pour Word, PowerPoint et LaTeX ([Valeurs, tableaux et graphiques dans vos documents](Documents-Word-PowerPoint-et-LaTeX.md)) ; absent sur téléphone et tablette |

## Préférences : à faire dès l’installation

Saisissez vos informations (nom, numéro d’ordre, adresse, téléphone, e-mail), reprises sur l’ordonnance, puis cliquez sur **Enregistrer**. La section **Expression des besoins par espèce** fixe l’unité d’expression des besoins (par exemple « par 1000 kcal »).

![Préférences.](images/30_param_preferences.png)

*Préférences.*

- **①** Les sections des paramètres.
- **②** Les coordonnées du praticien, reprises sur l’ordonnance.
- **③** **Enregistrer** les coordonnées.
- **④** **Expression des besoins par espèce** : l’unité dans laquelle les besoins sont affichés.
- **⑤** Cliquez sur une espèce pour changer son unité (par exemple « par 1000 kcal »).

## Interface

![Langue et taille de l’interface.](images/29_param_interface.png)

*Langue et taille de l’interface.*

La langue change aussitôt, sans redémarrer. La version web reprend celle du navigateur à chaque ouverture.

L’échelle agrandit ou réduit tout l’écran : textes, boutons, champs et fenêtres. Sur un écran étroit, une grande échelle fait passer l’application à la disposition d’un téléphone. Le réglage est gardé sur l’appareil ; dans la version web, seulement jusqu’à la fermeture de la page.

## Import, export et Excel

La section **Import/Export** exporte et importe des données au format API, avec une sélection avancée, et importe des aliments ou des animaux.

Elle reprend aussi les données des anciennes versions : **Importer depuis VetNutri 2** lit le dossier `db` d’une installation (application pour ordinateur), et **Importer des références de VetNutri 1** lit un fichier `.vbnr.json`.

Dans un fichier de références, chaque besoin indique son unité : par Mcal (par 1000 kcal), par kg de poids, par kg de poids métabolique, par kg de matière sèche, en valeur absolue ou en ratio. Un besoin dont l’unité n’est pas reconnue (par exemple « DM ») n’est pas importé : il apparaît dans le compte rendu de l’import, pour que vous corrigiez le fichier.

![Import et export de données.](images/31_param_import_export.png)

*Import et export de données.*

Plus bas dans la même section, **Importer et exporter des aliments (CSV pour Excel)** traite les aliments en CSV : séparateur point-virgule, encodage UTF-8, une ligne d’en-têtes, une colonne par nutriment avec l’unité dans l’en-tête. Une prévisualisation permet de vérifier les données avant de confirmer l’import. Si des colonnes portent un nutriment que l’application ne connaît pas, elle demande à la fin lesquels créer ; les valeurs des autres sont oubliées.

![Import et export des aliments en CSV.](images/32_param_excel.png)

*Import et export des aliments en CSV.*

## Recettes

![Recettes enregistrées.](images/33_param_recettes.png)

*Recettes enregistrées.*

## Administration

![Administration de la base.](images/34_param_administration.png)

*Administration de la base.*

- **①** Relancer l’import automatique des données initiales (aliments, référentiels, conseils).
- **②** Ajouter une même référence bibliographique à de nombreux aliments.
- **③** **Gérer les sauvegardes** ([Sauvegardes](Paramètres.md#sauvegardes)).
- **④** Les actions irréversibles : vider une base de données.

> **Attention**
>
> Les boutons rouges **Vider la base de données…** suppriment définitivement les aliments, les animaux, les référentiels, les équations ou les bibliographies. Faites une sauvegarde avant de les utiliser.

Quand l’appareil est associé à un espace (section **Compte et synchronisation**), la base d’aliments, de référentiels, d’équations et de références est gérée par le serveur : l’import automatique et l’effacement de ces tables sont désactivés, et la suppression des animaux est aussi faite dans l’espace à la synchronisation suivante. Après un changement d’espace, les fiches de l’espace quitté restent sur l’appareil sans être envoyées au nouvel espace ; la section **Compte et synchronisation** propose de les retirer.

## Sauvegardes

**Administration** \> **Gérer les sauvegardes** liste les sauvegardes avec leur date, leur contenu et leur taille. **Nouvelle sauvegarde** en crée une ; sur chaque ligne, une icône la restaure et une autre la supprime.

![Gestion des sauvegardes.](images/35_sauvegardes.png)

*Gestion des sauvegardes.*

- **①** **Nouvelle sauvegarde**.
- **②** La date et le fichier de la sauvegarde.
- **③** Son contenu : animaux, aliments, équations, conseils, et sa taille.
- **④** Restaurer cette sauvegarde : ses données sont fusionnées avec les données actuelles, après une sauvegarde automatique préalable.
- **⑤** Supprimer la sauvegarde.

> **À retenir**
>
> Faites une sauvegarde avant toute opération importante : import massif, vidage d’une base, changement d’ordinateur. Copiez de temps en temps une sauvegarde hors de l’ordinateur.

## Analyses croisées

**Quand l’utiliser ?** Pour comparer de nombreuses consultations : travaux dirigés, séries de cas, examens.

Ouvrez-les avec l’icône **Analyses croisées**, à gauche des paramètres dans la barre de la liste des animaux ([figure](Écran-principal.md)). Filtrez par espèce, mots-clés, identifiant d’examen ou d’exercice (bouton **Filtres**), cochez les consultations, puis ouvrez l’analyse ou la notation. Le résumé de droite compte toutes les consultations cochées, même celles masquées par un filtre : ce sont elles que l’analyse utilise.

L’analyse affiche les rations actuelles, proposées ou toutes, et deux onglets :

- **Graphique** : Un nutriment ou un rapport (liste avec recherche), en barres par ration (triables par valeur) ou en boîtes à moustaches actuelles / proposées, avec moyenne, écart-type, médiane, minimum et maximum de la série.
- **Statistiques** : Pour chaque nutriment, les rations actuelles et proposées côte à côte et l’écart relatif des moyennes. Les nutriments non renseignés d’une ration sont écartés de ses statistiques ($`n`$ indique le nombre de rations retenues).

![Analyses croisées.](images/36_analyses_croisees.png)

*Analyses croisées.*

**Notation d’un examen.** **Ouvrir la notation** propose les examens et exercices présents dans les copies, puis quatre étapes, toujours visibles en haut de l’écran :

- **Copies** : Importer un lot de fichiers JSON (**Choisir les fichiers JSON…** ; sur ordinateur, un dossier entier) ou le CSV de Moodle (liens jsonbin). Pour une nouvelle notation, saisir l’examen et l’exercice avec **Autre examen…**, puis importer : les copies sans examen y sont rattachées, et le nom du fichier sert de numéro d’étudiant manquant. La liste signale les copies sans numéro d’étudiant et les numéros en double (chaque copie garde sa propre note).
- **Analyse** : Distribution de chaque mesure sur les copies, avec le nombre de copies comprises dans les bornes choisies ; **Ajouter au barème** en fait un critère. Seule la première ration proposée de chaque copie compte ; les copies sans ration proposée sont signalées.
- **Barème** : Sections activables (ingrédients exigés ou interdits, quantité, densité énergétique en kcal/g, nutriments, référentiel, conseils) et critères personnalisés. Le total des points est comparé à la note maximale ; **Ramener le total du barème sur la note maximale** rend la note proportionnelle aux points obtenus. Une section active sans condition est signalée : elle ne rapporte aucun point.
- **Notes** : Moyenne, médiane, répartition des notes et réussite par critère (un critère validé par presque toutes les copies, ou par aucune, ne départage pas les étudiants), puis le détail de chaque copie et sa note manuelle éventuelle.

**Voir la copie** (étapes **Copies** et **Notes**) ouvre la fiche de l’animal en lecture seule : rien n’y est enregistré, et le bouton **Retour à la notation** ramène à l’étape quittée, sans perdre les notes calculées. **Enregistrer la notation** réunit dans un seul fichier le barème, ses versions, les notes et les copies (animaux, consultations, aliments et référentiels utilisés) ; **Reprendre une notation…** restaure ce fichier, y compris sur un autre poste.

## Compte et synchronisation

**Est-ce obligatoire ?** Non. Sans compte, l’application fonctionne comme avant, entièrement sur l’appareil. Un compte sert à retrouver ses dossiers sur plusieurs appareils et dans la version web, à travailler à plusieurs dans un cabinet ou une école, à rendre et noter des examens en ligne et à proposer des fiches pour la base partagée.

**Créer un compte.** Depuis la version web ([Version web](Version-web.md)), **Créer un compte** sur l’écran de connexion : adresse, mot de passe, nom affiché, profession, numéro d’ordre et clé d’invitation facultatifs, et la case d’acceptation des conditions d’utilisation et de la politique de confidentialité (jamais cochée d’avance ; les deux textes s’ouvrent par les liens sous le formulaire). Confirmez votre adresse par le lien reçu ; un administrateur valide ensuite le compte, sauf si une clé d’invitation d’un cabinet ou d’une école l’a déjà rattaché.

**Mot de passe oublié ?** Le lien est sur la page de connexion de la version web et sous le mot de passe dans l’application. Indiquez l’adresse du compte, puis ouvrez le lien reçu par courriel : il est valable une heure et ne sert qu’une fois. Le nouveau mot de passe ferme toutes les sessions ouvertes et détache un compte Google ou Apple relié. Le code de double authentification reste demandé.

**Associer l’appareil**, Paramètres \> **Compte et synchronisation** :

1.  **Serveur** : saisissez l’adresse du serveur, puis **Enregistrer l’adresse**.
2.  **Connexion** : adresse électronique, mot de passe et, s’il est demandé, le code de double authentification (ou un code de secours).
3.  **Espace synchronisé** : choisissez l’espace (personnel, cabinet ou école ; votre rôle est indiqué). Au premier choix, une fenêtre récapitule les données de l’appareil par table : **Envoyer** les copie dans l’espace, **Ne pas envoyer (rester local)** laisse l’appareil tel qu’il était.

Ensuite la synchronisation tourne seule ; **Synchroniser maintenant** la relance. Ce qui a été fait sur les autres postes arrive au retour dans l’application, à l’ouverture d’une fiche, puis de lui-même : au bout d’une à cinq minutes si d’autres postes travaillent dans l’espace, de dix minutes sinon. Un poste laissé sans y toucher ne demande rien au serveur. Hors ligne, les modifications sont gardées et partent à la reconnexion. La section **État** indique la dernière synchronisation, les modifications en attente, les envois refusés et la version de la base partagée.

**Mise à jour demandée.** Une application plus ancienne que le site ne se synchronise plus : un bandeau l’annonce et **Mettre à jour l’application** ouvre la page de téléchargement. Vous pouvez continuer à travailler ; vos modifications restent sur l’appareil et partent après la mise à jour.

**Une même fiche modifiée sur deux postes.** Rien n’est effacé sans vous le demander.

- Vous avez changé le poids, votre collègue l’observation : les deux modifications sont gardées, sans question.
- Vous avez changé tous les deux le même champ : la valeur déjà enregistrée reste en place, la vôtre est gardée. Un bandeau le dit en haut de l’écran ; **Choisir** montre les deux versions côte à côte, avec l’auteur et la date de l’autre. **Garder la version enregistrée** abandonne la vôtre, **Reprendre ma version** la remet en place ; décochez un champ pour y garder la valeur enregistrée.
- Vous avez modifié tous les deux la même ration : les deux rations sont dans la consultation, la vôtre avec la mention « autre version ». Elles ne sont jamais mélangées. Gardez l’une, l’autre ou les deux.
- L’un a supprimé la fiche, l’autre l’a modifiée : elle est gardée. Supprimez-la de nouveau si c’est voulu.

**Plus tard** referme le bandeau ; les choix en attente restent dans **Conflits (versions écartées)**, avec les autres versions écartées. Un envoi refusé (rôle en lecture seule, fiche partagée modifiée sur l’appareil…) est listé dans **Envois refusés**, avec **Réessayer**.

**Base partagée et groupes.** Les fiches de la base partagée et celles qu’un groupe partage avec votre espace sont en lecture seule ; un bandeau l’indique en haut de la fiche avec **Dupliquer dans ma base** et **Demander une révision**. Une fiche de votre espace peut être soumise par **Proposer pour la base partagée** ; leur suivi est dans **Mes propositions pour la base partagée**. Quand un aliment utilisé dans une ration a une nouvelle version, la ration propose **Mettre à jour**.

**Changer d’espace ou arrêter.** Changer d’espace demande confirmation ; les fiches de l’espace quitté restent sur l’appareil, ne partent plus et peuvent être retirées (**Données d’anciens espaces**). **Se déconnecter** ferme la session sans dissocier l’appareil ; **Dissocier cet appareil** arrête la synchronisation en gardant les données sur l’appareil.

## Mon compte : vos données et la confidentialité

La section **Mon compte** est en tête de Paramètres \> **Compte et synchronisation** (application connectée) ou de Paramètres \> **Compte** (version web). Sans compte, elle indique seulement qu’il faut se connecter : rien ne quitte alors l’appareil, en dehors des fonctions de partage que vous utilisez explicitement (partage par lien ou QR code).

- **Conditions d’utilisation et confidentialité** : La version que vous avez acceptée, et les liens vers les **Conditions d’utilisation** et la **Politique de confidentialité**. Quand une nouvelle version est publiée, lisez-la puis cochez la case et **Accepter** (la version web le propose aussi à la connexion ; **Plus tard** remet la décision). Si le serveur publie une version plus récente que celle connue de l’application, mettez d’abord l’application à jour.
- **Exporter mes données** : Un fichier JSON avec tout ce que le serveur garde à votre nom : profil, conditions acceptées, appartenances et rôles, espaces dont vous êtes le seul membre avec toutes leurs données en clair, propositions, décisions de recherche, copies d’examen et notes publiées. Les données des cabinets et écoles partagés avec d’autres membres ne sont pas dans ce fichier : demandez-les au responsable de l’espace.
- **Une idée, un bug ?** : **Écrire aux administrateurs** ouvre une fenêtre pour proposer une amélioration ou signaler un problème (aussi accessible depuis le bouton du compte, en haut de la liste des animaux). La version de l’application et la plateforme partent avec le message. **Mes messages** montre ceux que vous avez envoyés, s’ils sont traités, et permet de les effacer. N’y mettez pas de donnée personnelle.
- **Supprimer mon compte** : La fenêtre montre d’abord les conséquences : espaces effacés avec leurs données (espace personnel, espaces dont vous êtes le seul membre), espaces quittés (leurs données restent, sans votre nom), copies d’examen effacées. Saisissez le mot de passe et, si la double authentification est active, un code, puis **Supprimer définitivement**. La suppression est refusée tant que vous êtes le seul responsable d’un cabinet ou d’une école qui a d’autres membres ou des étudiants : confiez d’abord ce rôle à un autre membre. Elle l’est aussi tant qu’un de ces espaces effacés est le seul responsable d’un groupe de partage qui a d’autres membres : nommez d’abord un autre espace responsable. La fenêtre annonce les groupes supprimés (sans autre membre) et les groupes quittés, dont les membres ne verront plus vos fiches partagées. Dans l’application installée, les données restent sur l’appareil, qui n’est plus associé à aucun espace ; dans la version web, la page revient à la connexion.

> **Attention**
>
> La suppression est définitive : exportez vos données avant si vous voulez les garder. Les fiches d’un espace supprimé que vous partagiez avec un groupe disparaissent aussi pour les autres membres du groupe.

Les liens vers les conditions d’utilisation et la politique de confidentialité figurent aussi dans la fenêtre des conditions générales du premier lancement (**Lire et accepter les conditions**) et sur l’écran de connexion de la version web.

## Examens en ligne (écoles)

**Quand l’utiliser ?** Pour faire rendre et noter un examen sans échanger de fichiers. Il faut un compte, sauf aux étudiants d’une épreuve sans compte ([Épreuve sans compte étudiant](Paramètres.md#épreuve-sans-compte-étudiant)) : version web, ou application installée associée à un compte (Paramètres \> **Compte et synchronisation**). L’écran **Examens en ligne** s’ouvre par l’icône en forme d’école de la barre de la liste des animaux.

**Enseignant** (vétérinaire ou responsable d’une école), onglet **Enseignant** :

1.  **Créer une école** si besoin, puis **Créer une clé d’inscription (30 jours)** : la clé n’est montrée qu’une fois, transmettez-la aux étudiants.
2.  **Nouvel examen** : titre, identifiants d’examen et d’exercice (ceux de la notation), consignes, ouverture et clôture (heure locale), état. **Brouillon** : invisible des étudiants ; **Publié** : remise possible entre l’ouverture et la clôture ; **Clos** : plus aucune remise.
3.  Après la clôture, ouvrez l’espace de l’école puis **Ouvrir la notation** : à l’étape **Copies**, **Copies remises en ligne** trouve l’examen et **Charger les copies remises** les importe (une copie déjà chargée n’est pas réimportée, celle d’une remise précédente est remplacée). Les copies ne se chargent que dans l’espace de l’école : si un autre espace est ouvert, la carte l’indique. Une copie ne remplace aucune de vos fiches : un référentiel ou un aliment que vous n’avez pas est importé à part, sous un identifiant propre à la copie. Chaque copie porte le courriel du compte de l’étudiant, précédé de son numéro (que l’étudiant déclare lui-même). Notez comme d’habitude.
4.  À l’étape **Notes**, **Notes en ligne** \> **Publier les notes** : chaque étudiant voit sa note et le détail par critère, et seulement la sienne. La publication attend la clôture de l’examen ; avant, **Enregistrer les notes** les envoie sans les montrer. Une note calculée avant une nouvelle remise de l’étudiant est signalée comme portant sur une remise précédente : rechargez les copies et recalculez. **Envoyer les notes à jour** après une correction, **Dépublier** pour les masquer.

**Étudiant**, onglet **Étudiant** : saisissez la clé de l’école et **Rejoindre** (ou donnez-la à la création du compte), puis votre numéro d’étudiant. L’école ne voit que les copies rendues, jamais le reste de votre espace. Traitez le cas dans votre espace, ouvrez la fiche de l’animal, menu **Rendre ma copie** : choisissez l’examen et la consultation, puis **Rendre**. La copie (l’animal, cette consultation et ses rations) est figée au moment de la remise. Une nouvelle remise avant la clôture remplace la précédente ; après la clôture, la remise est refusée. La note apparaît dans **Mes examens** quand l’enseignant la publie.

### Épreuve sans compte étudiant

Les étudiants n’ont besoin ni de compte ni d’adresse électronique : leur **identifiant étudiant** et le **code de l’épreuve** suffisent. Deux façons de faire :

- **tous ensemble, en salle surveillée**, jusqu’à la clôture de l’examen. L’identifiant n’est pas secret : c’est le surveillant qui voit qui compose ;
- **chacun quand il veut**, pour un temps limité : par exemple une heure, à prendre dans le mois. Chaque étudiant a alors son **code personnel**, à la place du code de l’épreuve.

**Avant l’épreuve**, onglet **Enseignant** :

1.  Créez l’examen et publiez-le (**Publié**), avec ses heures d’ouverture et de clôture.
2.  **Épreuve sans compte** \> **Choisir le cas** : choisissez une fiche de l’espace ouvert, puis les consultations à montrer. Les étudiants en reçoivent une copie anonymisée, avec la ration actuelle de la première consultation, mais sans vos rations proposées, votre compte rendu ni votre ordonnance. Relisez les textes : l’application n’y retire que les noms qu’elle connaît.
3.  **Fiche à remplir** (facultatif), dans la même fenêtre : **Donner la fiche sans ses valeurs**. Voir ci-dessous.
4.  **Plusieurs cas** (facultatif) : **Ajouter un cas**, puis **Cas par étudiant**. Chaque étudiant en traite un seul, plusieurs, ou tous. S’il ne les a pas tous, les siens sont tirés au sort à son entrée ; tous sont donnés aussi souvent. Voir ci-dessous.
5.  **Nombre de rations à proposer** : de 0 à 10, une par défaut. L’étudiant le lit en haut de sa copie. Un plan évolutif compte pour une ration.
6.  **Questions** (facultatif) : **Ajouter une question**. Voir ci-dessous.
7.  **Départ des étudiants** : **Tous ensemble, jusqu’à la clôture**, ou **Chacun quand il veut**, avec le temps pour composer. Voir ci-dessous.
8.  Collez la liste des étudiants depuis votre tableur (identifiant, puis nom), et **Ajouter**.

**Un animal sans valeurs.** L’étudiant reçoit une fiche vide : seules restent l’espèce et la date des consultations. Il saisit l’identité, le poids, la note d’état corporel et la ration actuelle comme pour un vrai cas, d’après un énoncé. L’application prépare cet énoncé avec ce que dit votre fiche, sans le poids idéal, le référentiel ni les coefficients. Relisez-le, et adaptez-le : vous pouvez y raconter le cas autrement, ou en retirer une donnée. L’étudiant le lit à côté de sa fiche, sous la consigne. Un troupeau ne se donne pas sans ses valeurs.

![La fiche donnée sans ses valeurs, et l’énoncé à relire.](images/60_fiche_a_remplir.png)

*La fiche donnée sans ses valeurs, et l’énoncé à relire.*

![Ce que reçoit l’étudiant : la fiche à remplir, et l’énoncé à côté.](images/61_epreuve_fiche_vide.png)

*Ce que reçoit l’étudiant : la fiche à remplir, et l’énoncé à côté.*

**Plusieurs cas par étudiant.** Il entre une seule fois et passe librement d’un cas à l’autre, par les boutons **Cas 1**, **Cas 2** sous le bandeau. Chaque cas a sa fiche, ses réponses et sa validation ; tous se rendent ensemble. Le nombre de rations et les questions posées sur **Tous les cas** sont demandés pour chacun : comptez-en le temps. Avant la remise, l’application dit ce qui manque, cas par cas.

![Deux cas dans la même épreuve.](images/64_epreuve_plusieurs_cas.png)

*Deux cas dans la même épreuve.*

**Chacun quand il veut.** Les heures d’ouverture et de clôture de l’examen donnent la période : du 1 au 31 mars, par exemple. Le temps de chaque étudiant court dès qu’il commence, et ne s’arrête pas s’il ferme la page. Sa copie part d’elle-même à la fin.

- **Donnez à chacun son code** : **Codes personnels**, puis **Copier la liste**, à coller dans un tableur (identifiant, nom, code et lien). Envoyez à chacun le sien, et à lui seul : qui a le code peut commencer à sa place.
- Avant de commencer, l’étudiant lit le temps qu’il aura. Son temps ne part que lorsqu’il clique sur **Commencer**.
- **Après une panne**, il revient seul, avec le même code, et retrouve sa copie enregistrée. Son temps a continué : **Donner du temps** lui en rend, et rouvre sa copie si elle est déjà partie. Le même bouton donne un **tiers temps** avant qu’il commence.
- **La clôture vaut pour tous** : qui commence une demi-heure avant n’a qu’une demi-heure.
- Personne ne surveille, et les premiers peuvent parler aux suivants : donnez plusieurs cas, tirés au sort. Les notes et le corrigé ne se lisent qu’après la clôture.

![Chacun à son heure : la durée, les codes personnels et la fin de chaque étudiant.](images/65_epreuve_depart_individuel.png)

*Chacun à son heure : la durée, les codes personnels et la fin de chaque étudiant.*

**Les questions** sont des réponses courtes ou des QCM, à une ou plusieurs bonnes réponses. Chacune vaut les points que vous fixez, et porte sur tous les cas ou sur un seul. Vous choisissez son moment :

- **Pendant le cas** : l’étudiant y répond en traitant le cas ;
- **Après la validation du cas** : il ne la découvre qu’une fois le cas validé. Le cas reste alors lisible, mais ne change plus : la question peut en donner la solution.

Les cas, les questions, le nombre de rations et le départ ne changent plus dès qu’un étudiant est entré : essayez-les avant.

![Saisie d’un QCM.](images/55_epreuve_questions.png)

*Saisie d’un QCM.*

**Pendant l’épreuve**, cliquez sur **Projeter le code** : le code, le QR code et le temps restant s’affichent en grand, sans le nom des étudiants ni vos questions. Ne projetez pas l’écran de gestion, qui les montre.

![L’écran à projeter dans la salle.](images/63_epreuve_projetee.png)

*L’écran à projeter dans la salle.*

La liste des étudiants montre qui compose, qui ne donne plus de nouvelles et qui a rendu sa copie, avec l’heure de l’engagement et celle de la remise. Si vous laissez revenir un étudiant qui avait rendu, l’heure de sa première remise reste affichée. Une copie ramassée est signalée comme non rendue, avec l’heure de son dernier enregistrement.

![Le code à afficher, et l’état de chaque étudiant.](images/53_epreuve_enseignant.png)

*Le code à afficher, et l’état de chaque étudiant.*

**L’étudiant** clique sur **Passer un examen** à la page de connexion du site, et tape le code et son identifiant. L’application affiche le nom que vous avez donné : il le confirme, et s’engage à ne pas tricher, en cochant une seule case. Si ce n’est pas lui, **Ce n’est pas moi** le ramène à la saisie, code déjà rempli, et rien n’est réservé : il vérifie son identifiant et le retape. Si son nom est seulement mal écrit, **Corriger mon nom** lui permet de le réécrire. Sa copie porte le nom corrigé, et votre liste d’étudiants montre les deux noms : vérifiez qu’il s’agit bien d’une faute, et non de quelqu’un d’autre.

![Le nom à confirmer, avec l’engagement de ne pas tricher.](images/62_epreuve_nom.png)

*Le nom à confirmer, avec l’engagement de ne pas tricher.*

Il ne voit ensuite que son cas, la consigne et le temps restant. La consigne et l’énoncé restent affichés à droite de la fiche ; sur un petit écran, ils sont au-dessus. **Masquer l’énoncé** laisse toute la place à la fiche. Les questions sont dans le menu de gauche, sous **Ordonnance**, avec le nombre de réponses déjà données. Sa copie s’enregistre toute seule ; **Rendre ma copie** termine l’épreuve. À la fin du temps, elle part d’elle-même.

Quand des questions suivent le cas, le bouton est d’abord **Valider le cas**. Avant de valider le cas ou de rendre la copie, l’application demande de confirmer, et dit ce qui manque : rations proposées en moins ou en trop, aucune référence générale choisie, questions sans réponse ; et, dans une fiche à remplir, poids non saisi ou ration actuelle vide. Il peut confirmer quand même. Pour que le nombre de rations compte dans la note, ajoutez un critère **Nombre de rations** au barème ; lui compte chaque étape d’un plan évolutif.

![La copie de l’étudiant.](images/54_epreuve_etudiant.png)

*La copie de l’étudiant.*

![Après la validation : les questions, et le cas en lecture seule.](images/56_epreuve_apres_le_cas.png)

*Après la validation : les questions, et le cas en lecture seule.*

- **Un poste tombe en panne**, ou un étudiant a rendu trop tôt : **Autoriser une nouvelle connexion**. Il reprend sa dernière copie enregistrée sur n’importe quel poste. Sans cet accord, un identifiant déjà connecté est refusé.
- **Un étudiant est parti sans rendre** : après la clôture, **Ramasser** prend sa dernière copie enregistrée.
- **Tiers temps** : quand tous composent ensemble, créez un second examen, avec sa propre clôture et sa propre liste.
- **Un long texte** s’enregistre quand l’étudiant quitte l’éditeur : dites-leur d’en sortir avant la fin.

**Noter.** Les copies arrivent avec les autres : **Ouvrir la notation**. Leurs questions s’ajoutent au barème. À l’étape **Notes**, ouvrez une copie : les QCM sont déjà corrigés, et chaque réponse courte s’affiche avec la réponse attendue, pour que vous lui donniez ses points. D’ici là, elle compte zéro et la copie signale ce qui reste à noter. Vous pouvez aussi changer les points d’un QCM. Avec plusieurs cas, chacun devient un exercice (par exemple `EX1-1` et `EX1-2`) avec son propre barème ; l’étudiant qui en traite plusieurs a une note par cas, et lit leur total quand tous sont notés.

**Relire sa copie corrigée.** Une fois les notes publiées, l’étudiant clique sur **Passer un examen**, puis **Relire ma copie corrigée**, et tape son **code de relecture**. Il retrouve sa copie en lecture seule ; l’onglet **Correction** du menu donne sa note, le détail par critère, ses réponses et les réponses attendues. Ce code personnel s’affiche quand il rend sa copie ; s’il a commencé à son heure, c’est le code qui lui a ouvert l’épreuve. S’il l’a perdu, ou si vous avez ramassé sa copie, redonnez-le-lui : **Codes de relecture**, sous la liste des étudiants. Tant que les notes ne sont pas publiées, le code ne montre rien ; **Dépublier** referme l’accès. Le corrigé devient visible : changez vos questions d’une année à l’autre.

![La copie et sa correction.](images/57_epreuve_relecture.png)

*La copie et sa correction.*

### Cas à lire, sans note

Pour seulement faire lire un cas en TP ou en TD, sans note, aucun compte n’est nécessaire : [Fiches pour un TP ou un TD, sans compte](Fiches-pour-un-TP-ou-un-TD.md).

## Recherche sur données anonymisées

**Quand l’utiliser ?** Pour permettre, si vous le souhaitez, que les données de votre espace contribuent à des travaux de recherche en nutrition vétérinaire, sous forme anonymisée. Il faut un compte : version web, ou application installée associée à un espace (Paramètres \> **Compte et synchronisation**). Sans compte, la section n’affiche que son explication.

**Accord de l’espace** : Paramètres \> **Compte et synchronisation** (**Compte** dans la version web), section **Recherche sur données anonymisées**. Lisez l’information, cochez la case **J’ai lu l’information…** (elle n’est jamais cochée d’avance) puis **Donner l’accord**. L’accord est facultatif et distinct des conditions d’utilisation ; seul le responsable de l’espace (le titulaire pour un espace personnel) le donne ou le retire, les autres membres voient son état. **Retirer l’accord** vaut pour les extractions suivantes. L’historique des décisions reste affiché. Si la règle de confidentialité change, l’accord donné pour l’ancienne version n’est plus en vigueur et la section propose de le renouveler. Si le serveur annonce une règle plus récente que le texte affiché par votre application, la case est remplacée par un message : mettez l’application à jour pour lire la nouvelle règle avant de donner l’accord. Une école ne participe jamais à la recherche.

**Information des clients** : la même section donne la **Mention à remettre aux clients**, à reprendre dans votre affichage ou vos conditions. Si un client s’y oppose, ouvrez la fiche de son animal, section **Identification**, et cochez **Exclure de la recherche** : l’animal n’est plus jamais extrait. Un troupeau ne l’est jamais. Le rôle lecture voit la case sans pouvoir la modifier. Dans une application qui a changé d’espace, la fiche d’un animal de l’ancien espace n’affiche pas la case : son opposition se gère depuis cet espace (ré-associez l’appareil à cet espace, ou passez par la version web).

**Ce qui est extrait** : seul un administrateur du service réalise une extraction, pour une finalité et des critères précis. Les noms et coordonnées des propriétaires, le nom des animaux, l’identité des vétérinaires et des cliniques, les textes libres (observations, comptes rendus, prescriptions…) et les identifiants sont supprimés ; les dates deviennent des délais en jours, avec seulement l’année et la classe d’âge de la première consultation ; les combinaisons trop rares (espèce, race, sexe, stérilisation, âge, année) sont regroupées ou exclues. Le jeu de données n’est transmis, chiffré, qu’à un chercheur qui s’engage par écrit à ne pas chercher à réidentifier ; les résultats ne sont publiés que sous forme agrégée.

## Programmes de recherche

**Quand l’utiliser ?** Pour proposer à un client de faire participer son animal à une étude. Les études ouvertes aux animaux de cette espèce apparaissent sur la fiche, section **Identification**, carte **Programmes de recherche**. Sans étude en cours pour cette espèce, la carte n’apparaît pas. Il faut un compte de vétérinaire ou d’enseignant, et une fiche déjà synchronisée.

![Une étude ouverte, sur la fiche d’un chien.](images/39_programme_fiche.png)

*Une étude ouverte, sur la fiche d’un chien.*

1.  **Critères et documents** montre la description de l’étude, ses critères et ses documents : formulaire de consentement, descriptif, protocole. Cliquez sur un document pour enregistrer son PDF.
2.  Imprimez le formulaire de consentement, informez le propriétaire et faites-le signer. Vous gardez l’original : il ne s’envoie pas sur le site.
3.  **Inclure l’animal** : cochez chaque critère après l’avoir vérifié (un critère de non-inclusion se coche quand il est **absent**), puis la signature du consentement, et donnez sa date. Le bouton ne s’active que tout rempli.

![Vérifier les critères et dater le consentement.](images/40_programme_inclusion.png)

*Vérifier les critères et dater le consentement.*

L’animal reçoit un **numéro**, affiché sur sa fiche : c’est lui qui le désigne dans vos échanges avec l’équipe de recherche. Celle-ci voit le numéro, votre nom, celui de votre espace et les dates, jamais l’animal ni son propriétaire. **Aucune donnée du dossier n’est envoyée.**

**Retirer du programme** est possible à tout moment. Si le propriétaire s’oppose à la recherche, cochez **Exclure de la recherche** : l’animal est retiré de tous ses programmes. Un troupeau, une copie d’examen ou l’animal d’un espace école ne peut pas être inclus.

---

← [Gérer les données](Gérer-les-données.md) · → [Fiches pour un TP ou un TD, sans compte](Fiches-pour-un-TP-ou-un-TD.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
