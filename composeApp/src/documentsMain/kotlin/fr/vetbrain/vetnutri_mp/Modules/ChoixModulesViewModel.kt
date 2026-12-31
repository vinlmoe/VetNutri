package fr.vetbrain.vetnutri_mp.Modules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.estFicheDeLecture
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Fenêtre de choix : l'animal, la consultation, puis un graphique, une valeur ou un tableau, avec son aperçu, ou des
 * rations réparties en groupes, ou une analyse d'aliments. Rien n'est écrit dans la base ; comparaisons et analyses
 * sont gardées à côté.
 */
internal class ChoixModulesViewModel(
    private val demande: DemandeChoix,
    private val nouvelleSource: () -> SourceModules,
    enregistres: Enregistres,
    travail: CoroutineScope? = null
) : ViewModel() {
    private val comparaisons = enregistres.comparaisons
    private val analyses = enregistres.analyses
    private val travail = travail ?: viewModelScope
    private var source = nouvelleSource()

    /** État de la base que montre la fenêtre. */
    private var lu: String? = null

    /** Ration à montrer d'abord, tant que sa consultation n'est pas lue. */
    private var rationDemandee = demande.ration
    private val lecture = Mutex()
    private val enregistrement = Mutex()
    private var selection: Job? = null
    private var dessin: Job? = null
    private var ecriture: Job? = null
    private var index: Map<String, String> = emptyMap()

    private val _etat = MutableStateFlow(
        EtatChoix(
            demande.mode,
            largeur = if (demande.mode == ModeChoix.POWERPOINT) 22.0 else 14.0,
            remplace = demande.documents.firstOrNull()?.code.orEmpty(),
            onglet = demande.onglet, poids = demande.poids ?: ReglagePoids()
        )
    )
    val etat: StateFlow<EtatChoix> = _etat.asStateFlow()
    val documents: List<DossierDocument> get() = demande.documents

    /** Largeur du texte d'une page A4, ou d'une diapositive 16:9 (cm). */
    val largeurMax: Double = if (demande.mode == ModeChoix.POWERPOINT) 33.0 else 17.0

    init {
        lancer {
            lu = lire { etat() }
            val tous = lireListes()
            val depart = demande.animal?.takeIf { id -> tous.any { it.id == id } }
            choisirAnimal(depart ?: tous.firstOrNull()?.id, demande.consultation.takeIf { depart != null })
        }
        if (demande.onglet == OngletChoix.ALIMENTS) lancer { ouvrirAnalyses() }
        lancer { policesArrivees.drop(1).collect { dessiner() } }
    }

    /** Une erreur se montre dans la fenêtre, jamais dans l'autre : l'utilisateur regarde celle-ci. */
    private fun lancer(faire: suspend () -> Unit): Job = travail.launch {
        try {
            faire()
        } catch (e: ErreurModule) {
            _etat.update { it.copy(erreur = e.message) }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            signaler(e)
        }
    }

    /** Une lecture à la fois : la source garde ce qu'elle a déjà lu. */
    private suspend fun <T> lire(faire: suspend SourceModules.() -> T): T =
        withContext(AppDispatchers.IO) { lecture.withLock { source.faire() } }

    private suspend fun lireListes(): List<AnimalResume> {
        val tous = lire { animaux() }
            .filter { it.consultations > 0 && (!estFicheDeLecture(it.id) || it.id == demande.animal) }
            .sortedWith(compareByDescending(nullsFirst()) { it.derniere })
        index = tous.associate { it.id to Recherche.indexer(it.nom, it.dossier, it.race, it.proprietaire) }
        _etat.update { it.copy(animaux = tous, trouves = trouver(tous, it.recherche)) }
        if (_etat.value.onglet == OngletChoix.GROUPES || rationsLues) lireRations()
        return tous
    }

    /** La plus récente d'abord. */
    private suspend fun consultationsDe(animal: String): List<ConsultationResume> =
        lire { consultations(animal) }.sortedWith(compareByDescending(nullsFirst()) { it.date })

    /** Lues à la première ouverture de l'onglet des groupes : il y en a autant que de rations dans la base. */
    private var rationsLues = false

    private suspend fun lireRations() {
        rationsLues = true
        val rations = lire { rations() }
        _etat.update { it.copy(rations = rations) }
        relireComparaisons()
    }

    private fun trouver(animaux: List<AnimalResume>, texte: String): List<AnimalResume> =
        Recherche.mots(texte).let { mots -> animaux.filter { Recherche.correspond(mots, index[it.id].orEmpty()) } }

    /** Relit la base si elle a changé depuis, sans rien changer à ce qui est choisi. */
    fun relire() {
        if (_etat.value.animaux == null) return
        lancer {
            val neuve = nouvelleSource()
            val etat = withContext(AppDispatchers.IO) { neuve.etat() }
            if (etat != null && etat == lu) return@lancer
            lecture.withLock { source = neuve }
            alimentsLus = null
            lu = etat
            val tous = lireListes()
            val e = _etat.value
            if (e.animal == null || tous.none { it.id == e.animal }) return@lancer choisirAnimal(tous.firstOrNull()?.id)
            selection?.cancel()
            selection = lancer {
                val toutes = consultationsDe(e.animal)
                val choisie = e.consultation.takeIf { id -> toutes.any { it.id == id } }.orEmpty()
                _etat.update { it.copy(consultations = toutes, consultation = choisie) }
                charger(e.animal, choisie)
            }
        }
    }

    /** Échec d'une commande de la fenêtre. */
    fun signaler(e: Exception) {
        AppLog.w(TAG, "Fenêtre de choix : ${e.message}", e)
        _etat.update { it.copy(erreur = e.messageLisible()) }
    }

    fun oublierErreur() = _etat.update { it.copy(erreur = null) }

    fun chercher(texte: String) {
        _etat.update { e -> e.copy(recherche = texte, trouves = trouver(e.animaux.orEmpty(), texte)) }
        // Un seul animal reste : c'est lui
        _etat.value.trouves.singleOrNull()?.takeIf { it.id != _etat.value.animal }?.let { choisirAnimal(it.id) }
    }

    /** [consultation] : celle à montrer d'abord, vide pour « toujours la dernière », null pour la plus récente. */
    fun choisirAnimal(id: String?, consultation: String? = null) {
        if (id == null) {
            selection?.cancel()
            dessin?.cancel()
            val aucun = Apercu.Message(translate("documents.fenetre.aucunAnimal"))
            return _etat.update {
                it.copy(
                    animal = null, contenu = null, consultations = emptyList(), consultation = "", apercu = aucun
                )
            }
        }
        val toujoursLaDerniere =
            _etat.value.let { it.animal != null && it.consultation.isEmpty() && it.contenu != null }
        selection?.cancel()
        _etat.update {
            // Départ, objectif et courbe choisis à la main ne valent que pour un animal
            val poids = if (it.animal == null || it.animal == id) it.poids
            else it.poids.copy(courbe = null, depart = null, objectif = null, sansObjectif = false)
            it.copy(animal = id, contenu = null, consultations = emptyList(), ration = 0, poids = poids).sansApercu()
        }
        selection = lancer {
            val toutes = consultationsDe(id)
            val choisie = when {
                consultation != null && (consultation.isEmpty() || toutes.any { it.id == consultation }) -> consultation
                toujoursLaDerniere -> ""
                else -> toutes.firstOrNull()?.id.orEmpty()
            }
            _etat.update { it.copy(consultations = toutes, consultation = choisie) }
            charger(id, choisie)
        }
    }

    fun choisirConsultation(id: String) {
        val animal = _etat.value.animal ?: return
        selection?.cancel()
        _etat.update { it.copy(consultation = id, contenu = null, ration = 0).sansApercu() }
        selection = lancer { charger(animal, id) }
    }

    /** L'aperçu d'une autre consultation disparaît aussitôt ; groupes et aliments n'en dépendent pas. */
    private fun EtatChoix.sansApercu(): EtatChoix =
        if (onglet == OngletChoix.GROUPES || onglet == OngletChoix.ALIMENTS) this else copy(apercu = Apercu.Attente)

    private suspend fun charger(animal: String, consultation: String) {
        val contenu = lire { contenu(dossier(animal, consultation)) }
        val rations = contenu.dossier.rations
        val demandee = rations.indexOfFirst { it.uuid == rationDemandee }
        rationDemandee = null
        _etat.update { e ->
            e.copy(
                contenu = contenu,
                ration = if (demandee >= 0) demandee else e.ration.coerceIn(0, maxOf(0, rations.lastIndex)),
                // Un choix qui existe aussi ici est gardé d'un animal à l'autre
                figure = e.figure.takeIf { it in contenu.figures } ?: contenu.figures.firstOrNull() ?: e.figure,
                tableau = e.tableau.takeIf { it in contenu.tableaux } ?: contenu.tableaux.firstOrNull() ?: e.tableau,
                suivie = (contenu.suivies.firstOrNull { it.cle == e.suivie } ?: contenu.suivies.nommee("energie")
                    ?: contenu.suivies.firstOrNull())?.cle,
                nutriments = e.nutriments.filter { cle -> contenu.nutriments.any { it.cle == cle } }
            ).avecUneValeur()
        }
        dessiner()
    }

    private suspend fun contenu(d: DossierConsultation): ContenuDossier {
        val nonRenseigne = translate("documents.statut.nonRenseigne")
        val valeurs = d.valeurs().filter { it.texte != null && it.texte != nonRenseigne }
        val suivies = valeurs.filter { it.valeur != null && !it.cle.startsWith("ration") && it.cle !in SANS_SUIVI }
        val cles = valeurs.mapTo(HashSet()) { it.cle }
        return ContenuDossier(
            d, valeurs,
            figures = NomFigure.entries.filter {
                if (it == NomFigure.EVOLUTION) suivies.isNotEmpty() else d.figure(it.cle) { emptyList() } != null
            },
            tableaux = NomTableau.entries.filter { d.tableau(it.cle) != null },
            suivies = suivies,
            nutriments = tousLesNutriments().filter { it.label in cles }
                .map { ValeurProposee(it.label, nomTraduitNutriment(it)) }
        )
    }

    private fun EtatChoix.avecUneValeur(): EtatChoix =
        valeursProposees.let { v -> if (v.any { it.cle == valeur }) this else copy(valeur = v.firstOrNull()?.cle) }

    fun choisirRemplace(code: String) = _etat.update { it.copy(remplace = code) }

    private fun changer(retouche: EtatChoix.() -> EtatChoix) {
        _etat.update { it.retouche() }
        dessiner()
    }

    fun choisirOnglet(onglet: OngletChoix) {
        changer { copy(onglet = onglet, apercu = Apercu.Attente).avecUneValeur() }
        if (onglet == OngletChoix.GROUPES && !rationsLues) lancer { lireRations() }
        if (onglet == OngletChoix.ALIMENTS && _etat.value.analyses == null) lancer { ouvrirAnalyses() }
    }

    fun choisirFigure(figure: NomFigure) = changer { copy(figure = figure) }
    fun reglerPoids(poids: ReglagePoids) = changer { copy(poids = poids) }
    fun choisirRation(rang: Int) = changer { copy(ration = rang).avecUneValeur() }
    fun choisirSuivie(cle: String) = changer { copy(suivie = cle) }
    fun choisirNutriments(cles: List<String>) = changer { copy(nutriments = cles) }
    fun choisirTableau(tableau: NomTableau) = changer { copy(tableau = tableau) }
    fun chercherValeur(texte: String) = changer { copy(rechercheValeur = texte).avecUneValeur() }
    fun choisirValeur(cle: String) = changer { copy(valeur = cle) }
    fun choisirLargeur(largeur: Double) = _etat.update { it.copy(largeur = largeur) }

    private fun dessiner() {
        dessin?.cancel()
        if (demande.mode == ModeChoix.ANIMAL) return
        dessin = lancer {
            val e = _etat.value
            // Pas encore lu : la fin de la lecture redessinera
            val attendu: Any? = when (e.onglet) {
                OngletChoix.FIGURE, OngletChoix.TABLEAU -> e.contenu
                OngletChoix.ALIMENTS -> e.analyses
                OngletChoix.VALEUR, OngletChoix.GROUPES -> Unit
            }
            if (attendu == null) return@lancer
            val apercu = try {
                e.apercuDeLOnglet() ?: Apercu.Message(translate("documents.fenetre.sansDonnees"))
            } catch (erreur: ErreurModule) {
                Apercu.Message(erreur.message.orEmpty())
            } catch (erreur: Exception) {
                erreur.rethrowIfCancellation()
                AppLog.w(TAG, "Aperçu impossible : ${erreur.message}", erreur)
                Apercu.Message(erreur.messageLisible())
            }
            _etat.update { it.copy(apercu = apercu, sujetMontre = e.sujet) }
        }
    }

    /** Null : rien à montrer. */
    private suspend fun EtatChoix.apercuDeLOnglet(): Apercu? = when (onglet) {
        OngletChoix.FIGURE -> contenu?.takeIf { figure in it.figures }?.dossier?.let { d ->
            image(lire { d.figure(nomFigure) { historique(d) } }, lire { donneesFigure(d) })
        }
        OngletChoix.VALEUR ->
            contenu?.valeurs?.firstOrNull { it.cle == valeur }?.let { Apercu.Texte(it.texte.orEmpty(), it.valeur) }
        OngletChoix.TABLEAU -> contenu?.dossier?.let { d -> lire { d.tableau(nomTableau) } }?.let { Apercu.Tableau(it) }
        OngletChoix.GROUPES -> when {
            comparaison.groupes.isEmpty() -> Apercu.Message(translate("documents.fenetre.groupes.vide"))
            valeursGroupes.isEmpty() -> Apercu.Message(translate("documents.fenetre.groupes.sansValeur"))
            else -> {
                val donnees = lire { donneesGroupes(comparaison, ValeurComparee.lire(valeursComparees())) }
                if (groupesEnTableau) donnees.tableau()?.let { Apercu.Tableau(it, donnees.brutes()) }
                else image(donnees.figure(), donnees.brutes())
            }
        }
        OngletChoix.ALIMENTS -> {
            val nom = nomAliments
            if (analyse == null || nom == null) Apercu.Message(translate("documents.fenetre.aliments.vide"))
            else montrerAliments(analyse, nom)
                ?: Apercu.Message(
                    translate("documents.fenetre.aliments.sansBesoin")
                ).takeIf { element.mesures.last == 0 }
        }
    }

    private suspend fun image(figure: FigureModule?, donnees: TableauModule?): Apercu.Image? =
        figure?.let { f -> withContext(AppDispatchers.IO) { Apercu.Image(f.enImage(150), f, donnees) } }

    /** Valeurs d'une ration, puis nutriments. */
    fun valeursComparables(): List<ValeurProposee> = ValeurBilan.entries.map { ValeurProposee(it.cle, it.libelle) } +
        tousLesNutriments().filter { it.label != "ENERGIE" }.map { ValeurProposee(it.label, nomTraduitNutriment(it)) }

    private suspend fun relireComparaisons() {
        val connues = _etat.value.rations.orEmpty().mapTo(HashSet()) { it.id }
        // Celles d'une autre base ne servent à rien ici
        val toutes = withContext(AppDispatchers.IO) { comparaisons.lire() }.filter { c ->
            c.groupes.any { g -> g.rations.any { it in connues } }
        }
        _etat.update { it.copy(comparaisons = toutes) }
    }

    fun choisirComparaison(cle: String) {
        ecriture?.cancel()
        lancer {
            enregistrement.withLock {
                // Un nom à peine tapé n'est pas encore écrit
                enregistrer()
                changer {
                    copy(comparaison = comparaisons.firstOrNull { it.cle == cle } ?: COMPARAISON_VIDE, groupe = 0)
                }
            }
        }
    }

    fun nommerComparaison(nom: String) {
        changer { copy(comparaison = comparaison.copy(nom = nom)) }
        garder(FIN_DE_FRAPPE)
    }

    fun choisirGroupe(rang: Int) = _etat.update { it.copy(groupe = rang) }

    /**
     * Range la ration dans le groupe que l'on remplit ; elle en sort si elle y est. Elle n'est jamais dans deux
     * groupes.
     */
    fun basculerRation(id: String) {
        val e = _etat.value
        val groupes = e.comparaison.groupes
        if (e.groupe >= groupes.size && groupes.size >= GROUPES_MAX) return
        val sortie = groupes.getOrNull(e.groupe)?.rations?.contains(id) == true
        val cible = groupes.getOrNull(e.groupe) ?: GroupeRations(nomLibre(groupes), emptyList())
        val rangs = if (e.groupe < groupes.size) groupes else groupes + cible
        val ranges = rangs.map { g ->
            g.copy(rations = if (g.nom == cible.nom && !sortie) g.rations - id + id else g.rations - id)
        }
        poser(ranges, cible.nom)
    }

    fun retirerGroupe(rang: Int) = poser(_etat.value.comparaison.groupes.filterIndexed { i, _ -> i != rang }, null)

    /** Refusé sans rien dire tant que le nom est vide ou déjà pris : le champ garde ce qui est tapé. */
    fun nommerGroupe(rang: Int, nom: String): Boolean {
        val groupes = _etat.value.comparaison.groupes
        val propre = nom.trim()
        if (propre.isEmpty() || groupes.withIndex().any { (i, g) -> i != rang && g.nom == propre }) return false
        val renommes = groupes.mapIndexed { i, g -> if (i == rang) g.copy(nom = propre) else g }
        changer { copy(comparaison = comparaison.copy(groupes = renommes)) }
        garder(FIN_DE_FRAPPE)
        return true
    }

    private fun nomLibre(groupes: List<GroupeRations>): String =
        generateSequence(groupes.size + 1) { it + 1 }.map { translate("documents.fenetre.groupes.nom", it.toString()) }
            .first { n -> groupes.none { it.nom == n } }

    private fun poser(groupes: List<GroupeRations>, cible: String?) {
        val gardes = groupes.filter { it.rations.isNotEmpty() }
        val rang = gardes.indexOfFirst { it.nom == cible }
        changer {
            copy(
                comparaison = comparaison.copy(groupes = gardes),
                groupe = if (rang < 0) minOf(groupe, gardes.size) else rang
            )
        }
        garder(0)
    }

    /** Une comparaison sans ration reste telle qu'elle était enregistrée : un document l'appelle peut-être. */
    private fun garder(attente: Long) {
        ecriture?.cancel()
        ecriture = lancer {
            delay(attente)
            // Un clic de plus n'interrompt pas l'écriture : la même comparaison serait enregistrée deux fois
            withContext(NonCancellable) { enregistrement.withLock { enregistrer() } }
        }
    }

    private suspend fun enregistrer() {
        val c = _etat.value.comparaison
        if (c.groupes.isEmpty() || (c.cle.isNotEmpty() && c.nom.isBlank())) return
        val enregistree = withContext(AppDispatchers.IO) {
            val complete = if (c.cle.isNotEmpty()) c else {
                // Donnée une fois pour toutes, même si le nom change ensuite : des documents l'appellent
                val (cle, nom) = comparaisons.nommer(c.nom.ifBlank { translate("documents.groupes.titre") })
                c.copy(cle = cle, nom = nom)
            }
            complete.also { comparaisons.enregistrer(it) }
        }
        if (c.cle.isEmpty()) _etat.update { e ->
            if (e.comparaison.cle.isNotEmpty()) e
            else e.copy(comparaison = e.comparaison.copy(cle = enregistree.cle, nom = enregistree.nom))
        }
        relireComparaisons()
        if (c.cle.isEmpty()) dessiner()
    }

    fun oublierComparaison() {
        ecriture?.cancel()
        lancer {
            enregistrement.withLock {
                val cle = _etat.value.comparaison.cle
                changer { copy(comparaison = COMPARAISON_VIDE, groupe = 0) }
                if (cle.isNotEmpty()) withContext(AppDispatchers.IO) { comparaisons.oublier(cle) }
                relireComparaisons()
            }
        }
    }

    /** Fenêtre fermée juste après une frappe : le nom tapé est gardé. */
    override fun onCleared() {
        val c = _etat.value.comparaison
        try {
            if (ecritureAnalyse?.isActive == true) _etat.value.analyse?.let { garderAnalyse(it) }
            val aGarder = c.cle.isNotEmpty() && c.nom.isNotBlank() && c.groupes.isNotEmpty()
            if (aGarder && c !in _etat.value.comparaisons) comparaisons.enregistrer(c)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Dernier nom non enregistré : ${e.message}")
        }
    }

    fun montrerRationsTrouvees(toutes: Boolean) = _etat.update { it.copy(tousLesTrouves = toutes) }
    fun chercherRation(texte: String) = _etat.update { it.copy(rechercheRation = texte) }
    fun choisirValeursGroupes(cles: List<String>) = changer { copy(valeursGroupes = cles.take(VALEURS_MAX)) }
    fun choisirExpression(expression: Expression) = changer { copy(expression = expression) }
    fun montrerEnTableau(tableau: Boolean) = changer { copy(groupesEnTableau = tableau, apercu = Apercu.Attente) }

    /** Dernière analyse lue : changer de graphique ne relit pas les aliments. */
    private var alimentsLus: DonneesAliments? = null
    private var ecritureAnalyse: Job? = null

    fun mesuresAliments(): List<ValeurProposee> = MesureAliment.toutes().map { ValeurProposee(it.cle, it.libelle) }

    /**
     * Celle que montre l'écran d'abord : la même déjà enregistrée, sinon une nouvelle, que Word ou LaTeX retrouveront.
     */
    private suspend fun ouvrirAnalyses() {
        val affiches = demande.aliments
        if (affiches == null) {
            val toutes = withContext(AppDispatchers.IO) { analyses.lire() }
            changer { copy(analyses = toutes, analyse = toutes.lastOrNull()) }
            return
        }
        val voulue = affiches.analyse()
        val nom = when {
            voulue.groupeB.isNotEmpty() && voulue.nomA.isNotEmpty() && voulue.nomB.isNotEmpty() ->
                translate("documents.aliments.nomGroupes", voulue.nomA, voulue.nomB)
            voulue.aliments.size == 1 ->
                lire { depots.aliments.getFoodsByUuids(voulue.aliments).values.firstOrNull()?.nom }
            else -> voulue.nomA.ifEmpty { null }
        }?.ifBlank { null } ?: translate("documents.aliments.nomAutomatique", voulue.aliments.size.toString())
        val (toutes, ouverte) = withContext(AppDispatchers.IO + NonCancellable) {
            enregistrement.withLock {
                val connue = analyses.lire().firstOrNull { it.memeContenu(voulue) }
                val gardee = connue ?: analyses.nommer(nom)
                    .let { (cle, nomGarde) -> voulue.copy(cle = cle, nom = nomGarde) }
                    .also { analyses.enregistrer(it) }
                analyses.lire() to gardee
            }
        }
        val (element, mesures) = affiches.element()
        changer {
            copy(
                analyses = toutes, analyse = ouverte, element = element,
                mesures = this.mesures + (element to mesures), matiereSeche = affiches.matiereSeche
            )
        }
    }

    private suspend fun montrerAliments(analyse: AnalyseAliments, nom: NomAliments): Apercu? {
        val nommee = analyse.copy(nom = analyse.nom.ifBlank { translate("documents.fenetre.aliments.analyse") })
        return lire {
            val lus = alimentsLus?.takeIf { it.analyse == nommee && it.lecture.matiereSeche == nom.matiereSeche }
                ?: donneesAliments(nommee, nom.matiereSeche).also { alimentsLus = it }
            if (nom.element.genre == Genre.TABLEAU) lus.tableau(nom)?.let { Apercu.Tableau(it, lus.brutes(nom)) }
            else image(lus.figure(nom), lus.brutes(nom))
        }
    }

    fun choisirAnalyse(cle: String) = changer { copy(analyse = analyses?.firstOrNull { it.cle == cle } ?: analyse) }
    fun choisirElement(element: ElementAliments) = changer { copy(element = element, apercu = Apercu.Attente) }
    fun choisirMesures(cles: List<String>) =
        changer { copy(mesures = if (cles.isEmpty()) mesures - element else mesures + (element to cles)) }
    fun choisirBase(matiereSeche: Boolean) = changer { copy(matiereSeche = matiereSeche) }

    /** Un nom vide n'est pas enregistré : le champ garde ce qui est tapé. */
    fun nommerAnalyse(nom: String) {
        val nommee = _etat.value.analyse?.copy(nom = nom) ?: return
        changer { copy(analyse = nommee, analyses = analyses?.map { if (it.cle == nommee.cle) nommee else it }) }
        ecritureAnalyse?.cancel()
        ecritureAnalyse = lancer {
            delay(FIN_DE_FRAPPE)
            withContext(AppDispatchers.IO + NonCancellable) { enregistrement.withLock { garderAnalyse(nommee) } }
        }
    }

    private fun garderAnalyse(a: AnalyseAliments) {
        if (a.nom.isNotBlank() && analyses.lire().any { it.cle == a.cle && it != a }) analyses.enregistrer(a)
    }

    fun oublierAnalyse() {
        ecritureAnalyse?.cancel()
        val cle = _etat.value.analyse?.cle ?: return
        lancer {
            val restantes = withContext(AppDispatchers.IO + NonCancellable) {
                enregistrement.withLock { analyses.oublier(cle).let { analyses.lire() } }
            }
            changer { copy(analyses = restantes, analyse = restantes.lastOrNull()) }
        }
    }

    fun valider() {
        _etat.value.choix?.let { demande.reponse.complete(it) }
    }

    fun fermer() {
        demande.reponse.complete(null)
    }

    /** « rex-couverture » : sans accent ni signe qu'un système refuse. */
    fun nomDeFichier(): String {
        val e = _etat.value
        val nom = when (e.onglet) {
            OngletChoix.GROUPES -> e.comparaison.nom.ifBlank { "comparaison" }
            OngletChoix.ALIMENTS -> e.analyse?.nom.orEmpty() + "-" + e.element.cle
            else -> e.animaux?.firstOrNull { it.id == e.animal }?.nom.orEmpty() + "-" + e.nomFigure
        }
        return nomEnTirets(nom).take(80).ifEmpty { "figure" }
    }

    private companion object {
        const val TAG = "Modules"

        /** Un nom se tape lettre à lettre : on l'écrit quand la frappe s'arrête (ms). */
        const val FIN_DE_FRAPPE = 600L

        /** Valeurs dont l'évolution n'apprend rien. */
        val SANS_SUIVI = setOf("nombre_rations", "poids_calcul")
    }
}
