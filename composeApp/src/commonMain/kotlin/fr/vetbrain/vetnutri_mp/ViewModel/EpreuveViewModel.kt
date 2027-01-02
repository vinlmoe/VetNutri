package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.EnLigne.CatalogueEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.DonneesVisiteur
import fr.vetbrain.vetnutri_mp.EnLigne.InstantaneTexte
import fr.vetbrain.vetnutri_mp.EnLigne.SourceInstantane
import fr.vetbrain.vetnutri_mp.Examens.CasDEpreuve
import fr.vetbrain.vetnutri_mp.Examens.CopieCorrigee
import fr.vetbrain.vetnutri_mp.Examens.CopieDuCas
import fr.vetbrain.vetnutri_mp.Examens.Epreuve
import fr.vetbrain.vetnutri_mp.Examens.IdentiteAConfirmer
import fr.vetbrain.vetnutri_mp.Examens.MemoireDuPoste
import fr.vetbrain.vetnutri_mp.Examens.PosteExamen
import fr.vetbrain.vetnutri_mp.Examens.ReponseQuestion
import fr.vetbrain.vetnutri_mp.Examens.codeDExamen
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Modèles de la fiche animal sur des données en mémoire (visiteur, étudiant en épreuve). */
class ModelesDeFiche(val donnees: DonneesVisiteur) {
    val detail = donnees.run {
        AnimalDetailViewModel(
            consultations, animaux, referentiels, preferences, aliments, equations, recettes, conseils
        )
    }
    val reglages = SettingsViewModel(
        animalRepository = donnees.animaux,
        foodRepository = donnees.aliments,
        recipeRepository = donnees.recettes,
        referenceEvRepository = donnees.referentiels,
        equationRepository = donnees.equations,
        biblioRefRepository = donnees.bibliographie,
        consultationRepository = donnees.consultations,
        conseilRepository = donnees.conseils,
        preferencesRepository = donnees.preferences
    )
    val prevision = PrevisionPoidsViewModel(
        lireReference = { donnees.referentiels.getReferenceEvById(it) },
        equations = donnees.equations,
        depot = donnees.previsionPoids
    )
}

enum class PhaseEpreuve {
    /** Saisie du code et de l'identifiant, puis confirmation du nom ([EcranEpreuve.aConfirmer]). */
    ENTREE,
    COMPOSITION,

    /** Remise en cours, ou refusée par une panne ([EcranEpreuve.erreur]). */
    REMISE,

    /** Copie rendue, épreuve terminée ou poste coupé : [EcranEpreuve.message]. */
    FINIE,

    /** L'étudiant relit sa copie corrigée, sans rien pouvoir changer : [EcranEpreuve.corrigee]. */
    RELECTURE
}

enum class Enregistrement { A_JOUR, EN_COURS, ECHEC }

/** Un cas ouvert sur ce poste : sa fiche, et les réponses telles que l'étudiant les voit. */
data class CasOuvert(val fiche: ModelesDeFiche, val reponses: Map<String, ReponseQuestion> = emptyMap())

data class EcranEpreuve(
    val phase: PhaseEpreuve = PhaseEpreuve.ENTREE,
    /** Nom trouvé pour l'identifiant tapé : l'étudiant le confirme avant d'entrer. */
    val aConfirmer: IdentiteAConfirmer? = null,
    /** L'étudiant a répondu que ce n'était pas lui : l'identifiant à vérifier. */
    val identifiantRefuse: String? = null,
    val epreuve: Epreuve? = null,
    /** Cas ouverts, dans l'ordre de l'épreuve ou de la copie corrigée. */
    val ouverts: List<CasOuvert> = emptyList(),
    /** Rang du cas affiché. */
    val courant: Int = 0,
    val chargement: Boolean = false,
    /** L'étudiant est entré, mais le cas n'a pas pu être chargé : reprendre, sans redemander le code. */
    val aReprendre: Boolean = false,
    val enregistrement: Enregistrement = Enregistrement.A_JOUR,
    val erreur: String? = null,
    val message: String? = null,
    /** Dans [PhaseEpreuve.REMISE] : c'est le cas qui part, et non toute la copie. */
    val validation: Boolean = false,
    /** Dans [PhaseEpreuve.FINIE] : la copie est bien arrivée. */
    val rendue: Boolean = false,
    /** Dans [PhaseEpreuve.FINIE] : code personnel qui rouvrira la copie, corrigée. */
    val codeDeRelecture: String? = null,
    val corrigee: CopieCorrigee? = null
) {
    val cas: CasDEpreuve? get() = epreuve?.cases?.getOrNull(courant)
    val fiche: ModelesDeFiche? get() = ouverts.getOrNull(courant)?.fiche
    val reponses: Map<String, ReponseQuestion> get() = ouverts.getOrNull(courant)?.reponses.orEmpty()
}

/**
 * Épreuve d'un étudiant, sans compte, en salle surveillée : il entre avec son identifiant et le code de la
 * session, traite ses cas, répond à leurs questions, et rend le tout. La copie est enregistrée sur le serveur pendant
 * l'épreuve, et rendue d'elle-même à la fin.
 */
class EpreuveViewModel(
    private val poste: PosteExamen,
    private val memoire: MemoireDuPoste,
    /** Instantané de la base partagée, lu avec le jeton du poste. */
    private val chargerInstantane: suspend (jeton: String) -> SourceInstantane,
    dispatcher: CoroutineDispatcher = AppDispatchers.Main,
    private val periode: Duration = 15.seconds,
    /** À la fin de l'épreuve, toute la salle rend en même temps : chaque poste attend un peu, au hasard. */
    private val etalement: Duration = 15.seconds
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _ecran = MutableStateFlow(EcranEpreuve())
    val ecran: StateFlow<EcranEpreuve> = _ecran.asStateFlow()

    /** Un seul échange à la fois sur la copie : un enregistrement ne part pas après la remise. */
    private val echange = Mutex()
    private var suivi: Job? = null
    /** Ce que le serveur a reçu de chaque cas : révision de la fiche, et réponses. */
    private class Recu(var revision: Long, var reponses: Map<String, ReponseQuestion>)

    private var recus: List<Recu> = emptyList()

    /** Avance de l'horloge du serveur sur celle du poste. */
    private var decalage = Duration.ZERO

    /** Une remise est partie sans réponse : elle est peut-être arrivée. */
    private var remiseSansReponse = false

    /** Temps qui reste avant la fin de l'épreuve ; null hors épreuve. */
    fun restant(): Duration? = _ecran.value.epreuve?.let { Instant.parse(it.closesAt) - (Clock.System.now() + decalage) }

    /** Code de la session, gardé entre la saisie et la confirmation du nom. */
    var codeDeSession: String? = null
        private set

    /** Cherche à qui est l'[identifiant] : l'étudiant confirme ensuite son nom ([confirmer]). */
    fun entrer(codeTape: String, identifiant: String): Job? {
        val code = codeDExamen(codeTape)
        if (code == null) {
            _ecran.update { it.copy(erreur = translate("epreuve.code.invalide")) }
            return null
        }
        if (_ecran.value.chargement) return null
        _ecran.update { it.copy(chargement = true, erreur = null) }
        return viewModelScope.launch {
            try {
                val identite = poste.identifier(code, identifiant.trim())
                codeDeSession = code
                _ecran.update { it.copy(chargement = false, aConfirmer = identite, identifiantRefuse = null) }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(chargement = false, erreur = e.messageLisible()) }
            }
        }
    }

    /** L'étudiant confirme son nom, ou le corrige ([nomCorrige]), et s'engage à ne pas tricher : il entre. */
    fun confirmer(nomCorrige: String? = null): Job? = _ecran.value.aConfirmer?.let { identite ->
        charger { poste.entrer(checkNotNull(codeDeSession), identite.identifier, nomCorrige?.trim()?.ouNullSiVide()).also { memoire.jeton = it.token } }
    }

    /** Ce n'est pas lui : rien n'est réservé, et il retape son identifiant, sans retaper le code. */
    fun refuserIdentite() =
        _ecran.update { it.copy(aConfirmer = null, identifiantRefuse = it.aConfirmer?.identifier, erreur = null) }

    /** Page rechargée, ou chargement interrompu : l'épreuve reprend où elle en était. */
    fun reprendre(): Job? = memoire.jeton?.let { jeton -> charger { poste.etat(jeton) } }

    /** Ouvre la copie corrigée avec le code de relecture personnel. */
    fun relire(codeTape: String): Job? {
        val code = codeDExamen(codeTape)
        if (code == null) {
            _ecran.update { it.copy(erreur = translate("epreuve.code.invalide")) }
            return null
        }
        if (_ecran.value.chargement) return null
        _ecran.update { it.copy(chargement = true, erreur = null) }
        return viewModelScope.launch {
            try {
                val corrigee = poste.relire(code)
                val catalogue = catalogue(code)
                val ouverts = corrigee.copies.map { CasOuvert(ouvrirFiche(catalogue, it.copy, lectureSeule = true)) }
                _ecran.value = EcranEpreuve(PhaseEpreuve.RELECTURE, ouverts = ouverts, corrigee = corrigee)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(chargement = false, erreur = e.messageLisible()) }
            }
        }
    }

    fun effacerErreur() = _ecran.update { it.copy(erreur = null) }

    private fun charger(lire: suspend () -> Epreuve): Job? {
        if (_ecran.value.chargement) return null
        _ecran.update { it.copy(chargement = true, erreur = null) }
        return viewModelScope.launch {
            try {
                noter(lire())
                ouvrir(checkNotNull(memoire.jeton))
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                if (e is ApiException && finDuPoste(e)) return@launch
                _ecran.update {
                    it.copy(chargement = false, aReprendre = memoire.jeton != null, erreur = e.messageLisible())
                }
            }
        }
    }

    private suspend fun ouvrir(jeton: String) {
        val cas = checkNotNull(_ecran.value.epreuve).cases
        val catalogue = catalogue(jeton)
        val ouverts = cas.map {
            CasOuvert(ouvrirFiche(catalogue, poste.copie(jeton, it.id), lectureSeule = it.valide), it.answers)
        }
        recus = ouverts.map { Recu(it.fiche.donnees.revision, it.reponses) }
        _ecran.update { it.copy(ouverts = ouverts, aReprendre = false) }
        composer()
    }

    /** Base partagée, commune à tous les cas. Lue d'abord : sans elle, ni aliment ni référentiel à choisir. */
    private suspend fun catalogue(jeton: String): CatalogueEnLigne {
        val instantane = try {
            chargerInstantane(jeton)
        } catch (e: ApiException) {
            if (e.status != 404) throw e
            InstantaneTexte("")
        }
        return CatalogueEnLigne(poste.valeurs(jeton)) { instantane }
    }

    private suspend fun ouvrirFiche(catalogue: CatalogueEnLigne, copie: String, lectureSeule: Boolean): ModelesDeFiche {
        val donnees = DonneesVisiteur.ouvrir(copie, catalogue)
        val animal = donnees.animaux.getAnimalById(donnees.animalId)
            ?: throw SyncException(translate("tp.erreur.illisible"))
        return ModelesDeFiche(donnees).also {
            it.detail.setAnimal(animal, lectureSeule = lectureSeule)
            // Cas validé ou copie corrigée : il reste les questions, ou la correction à lire
            if (lectureSeule) it.detail.navigateTo(AnimalDetailSection.QUESTIONS)
        }
    }

    /** Passe au cas de rang [rang] ; rien n'est perdu de celui que l'étudiant quitte. */
    fun choisirLeCas(rang: Int) = _ecran.update { if (rang in it.ouverts.indices) it.copy(courant = rang) else it }

    private fun composer() {
        _ecran.update { it.copy(phase = PhaseEpreuve.COMPOSITION, chargement = false, erreur = null) }
        suivi?.cancel()
        suivi = viewModelScope.launch { suivre() }
    }

    /** Réponse à une question du cas affiché. */
    fun repondre(questionId: String, reponse: ReponseQuestion) = _ecran.update { e ->
        e.copy(ouverts = e.ouverts.mapIndexed { i, o ->
            if (i == e.courant) o.copy(reponses = o.reponses + (questionId to reponse)) else o
        })
    }

    private suspend fun noter(epreuve: Epreuve) {
        decalage = Instant.parse(epreuve.serverTime) - Clock.System.now()
        _ecran.update { it.copy(epreuve = epreuve) }
        epreuve.cases.zip(_ecran.value.ouverts).forEach { (cas, ouvert) ->
            val fiche = ouvert.fiche
            if (cas.valide && !fiche.detail.lectureSeule.value)
                fiche.donnees.animaux.getAnimalById(fiche.donnees.animalId)?.let {
                    fiche.detail.setAnimal(it, lectureSeule = true)
                    fiche.detail.navigateTo(AnimalDetailSection.QUESTIONS)
                }
        }
    }

    /** Enregistre ce qui a changé, suit l'heure de fin, et rend la copie quand elle est passée. */
    private suspend fun suivre() {
        var muet = 0
        while (_ecran.value.phase == PhaseEpreuve.COMPOSITION) {
            delay((restant() ?: periode).coerceIn(50.milliseconds, periode))
            val fini = (restant() ?: periode) <= Duration.ZERO
            // Rien à enregistrer : un signe de vie sur deux suffit ; à la fin, l'enseignant a pu prolonger
            val demander = fini || muet >= 1
            muet = if (relever(demander)) 0 else muet + 1
            if (_ecran.value.phase == PhaseEpreuve.COMPOSITION && (restant() ?: periode) <= Duration.ZERO)
                return rendreMaintenant(automatique = true)
        }
    }

    /**
     * Enregistre les copies et les réponses qui ont changé, sinon interroge le serveur si [demander]. Vrai s'il a été
     * joint et que rien n'attend.
     */
    internal suspend fun relever(demander: Boolean): Boolean = echange.withLock {
        val jeton = memoire.jeton ?: return@withLock false
        if (_ecran.value.phase != PhaseEpreuve.COMPOSITION) return@withLock false
        val changes = _ecran.value.ouverts.indices.filter { copieChangee(it) || reponsesChangees(it) }
        if (changes.isEmpty() && !demander) return@withLock false
        if (changes.isNotEmpty()) _ecran.update { it.copy(enregistrement = Enregistrement.EN_COURS) }
        // Un cas refusé n'empêche pas d'enregistrer les autres
        var tout = true
        for (rang in changes) try {
            enregistrer(jeton, rang)
        } catch (e: Exception) {
            if (!continuerApres(e, rang)) return@withLock false
            tout = false
        }
        if (changes.isEmpty()) try {
            noter(poste.etat(jeton))
        } catch (e: Exception) {
            continuerApres(e)
            tout = false
        }
        _ecran.update { it.copy(enregistrement = if (tout) Enregistrement.A_JOUR else Enregistrement.ECHEC) }
        tout
    }

    /** Note un enregistrement manqué. Faux si l'épreuve est finie sur ce poste. */
    private fun continuerApres(e: Exception, rang: Int? = null): Boolean {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "Copie non enregistrée : ${e.message}")
        if (e !is ApiException) return true
        if (finDuPoste(e)) return false
        // Une validation dont la réponse s'est perdue : le prochain relevé la montrera
        if (e.code == "exam_case_validated" && rang != null)
            recus[rang].revision = _ecran.value.ouverts[rang].fiche.donnees.revision
        return true
    }

    /** Le cas validé, sa fiche ne se modifie plus. */
    private fun copieChangee(rang: Int): Boolean =
        _ecran.value.ouverts[rang].fiche.donnees.revision != recus[rang].revision &&
            _ecran.value.epreuve?.cases?.getOrNull(rang)?.valide == false

    private fun reponsesChangees(rang: Int): Boolean = _ecran.value.ouverts[rang].reponses != recus[rang].reponses

    private suspend fun enregistrer(jeton: String, rang: Int) {
        val cas = _ecran.value.epreuve?.cases?.getOrNull(rang)?.id ?: return
        val (fiche, reponses) = _ecran.value.ouverts[rang]
        if (copieChangee(rang)) {
            val revision = fiche.donnees.revision
            noter(poste.enregistrer(jeton, cas, exporter(fiche)))
            recus[rang].revision = revision
        }
        if (reponsesChangees(rang)) {
            noter(poste.repondre(jeton, cas, reponses))
            recus[rang].reponses = reponses
        }
    }

    private suspend fun copieDuCas(rang: Int): CopieDuCas = _ecran.value.run {
        CopieDuCas(checkNotNull(epreuve).cases[rang].id, exporter(ouverts[rang].fiche), ouverts[rang].reponses)
    }

    private suspend fun exporter(fiche: ModelesDeFiche): String {
        val animal = fiche.donnees.animaux.getAnimalById(fiche.donnees.animalId)
            ?: throw SyncException(translate("tp.erreur.illisible"))
        return fiche.donnees.avecAlimentsDonnes(fiche.reglages.exportAnimalJson(animal))
    }

    /**
     * Ce qui manque avant de valider le cas affiché ou de rendre la copie, à dire à l'étudiant qui va confirmer. Avec
     * plusieurs cas, la remise les regarde tous : chaque manque dit le sien.
     */
    suspend fun manques(): List<String> {
        val epreuve = _ecran.value.epreuve ?: return emptyList()
        if (epreuve.cases.size == 1 || _ecran.value.cas?.aValider == true)
            return _ecran.value.cas?.let { manquesDuCas(epreuve, it, _ecran.value.courant) }.orEmpty()
        return epreuve.cases.flatMapIndexed { rang, cas ->
            val nom = translate("epreuve.cas.numero", (rang + 1).toString())
            (manquesDuCas(epreuve, cas, rang) + listOfNotNull(translate("epreuve.manque.validation").takeIf { cas.aValider }))
                .map { "$nom : $it" }
        }
    }

    private suspend fun manquesDuCas(epreuve: Epreuve, cas: CasDEpreuve, rang: Int): List<String> {
        val (fiche, reponses) = _ecran.value.ouverts.getOrNull(rang) ?: return emptyList()
        val donnees = fiche.donnees
        val sansReponse = cas.questions.count { cas.ouverte(it) && reponses[it.id]?.vide != false }
        // La fiche de l'animal donne ses consultations sans leurs rations
        val consultations = donnees.consultations.getConsultationsForAnimal(donnees.animalId)
        // Les étapes d'un plan évolutif vont avec leur ration
        val proposees = consultations.flatMap { it.rations }
            .count { !it.actual && it.refRationParente == null && it.alimentMutableList.isNotEmpty() }
        val demandees = epreuve.proposedRations
        // Le cas validé, il est trop tard pour le changer
        val modifiable = !cas.valide
        return listOfNotNull(
            translate("epreuve.manque.poids").takeIf {
                modifiable && cas.blank && consultations.none { c -> (c.weight ?: 0.0) > 0.0 }
            },
            translate("epreuve.manque.actuelle").takeIf {
                modifiable && cas.blank &&
                    consultations.none { c -> c.rations.any { it.actual && it.alimentMutableList.isNotEmpty() } }
            },
            translate("epreuve.manque.reference").takeIf {
                modifiable && (cas.blank || demandees > 0) &&
                    consultations.all { it.referenceGeneraleId.isNullOrBlank() }
            },
            when {
                !modifiable || demandees == 0 || proposees == demandees -> null
                proposees == 0 && demandees == 1 -> translate("epreuve.manque.ration")
                else -> translate("epreuve.manque.rations", proposees.toString(), demandees.toString())
            },
            translate("epreuve.manque.questions", sansReponse.toString()).takeIf { sansReponse > 0 }
        )
    }

    /** L'étudiant rend le cas affiché (confirmé), ou réessaie après une panne : ses questions d'après lui sont données. */
    fun valider(): Job = viewModelScope.launch {
        envoyer(validation = true) { jeton ->
            val rang = _ecran.value.courant
            val copie = copieDuCas(rang)
            noter(poste.validerLeCas(jeton, copie))
            recus[rang].reponses = copie.answers
            composer()
        }
    }

    /** L'étudiant rend sa copie (confirmé), ou réessaie après une panne. */
    fun rendre(): Job = viewModelScope.launch { rendreMaintenant(automatique = false) }

    /** Revient à la copie après une remise qui n'a pas abouti. */
    fun revenir() {
        if (_ecran.value.phase != PhaseEpreuve.REMISE || _ecran.value.chargement) return
        composer()
    }

    private suspend fun rendreMaintenant(automatique: Boolean) =
        envoyer(validation = false, attente = if (automatique) etalement * Random.nextDouble() else Duration.ZERO) { jeton ->
            val remise = poste.rendre(jeton, _ecran.value.ouverts.indices.map { copieDuCas(it) })
            finir(translate("epreuve.rendue", dateHeureIsoLisible(remise.submittedAt)), rendue = true, remise.reviewCode)
        }

    private suspend fun envoyer(
        validation: Boolean, attente: Duration = Duration.ZERO, envoi: suspend (jeton: String) -> Unit
    ) {
        val fiches = _ecran.value.ouverts.map { it.fiche }.ifEmpty { return }
        if (_ecran.value.phase == PhaseEpreuve.FINIE || _ecran.value.chargement) return
        // La fiche quitte l'écran : ce qui est en cours de saisie s'enregistre de lui-même
        _ecran.update { it.copy(phase = PhaseEpreuve.REMISE, validation = validation, chargement = true, erreur = null) }
        fiches.forEach { attendreLesEcritures(it) }
        delay(attente)
        echange.withLock {
            val jeton = memoire.jeton ?: return
            try {
                envoi(jeton)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                if (e is ReseauException && !validation) remiseSansReponse = true
                if (e is ApiException && finDuPoste(e)) return
                _ecran.update { it.copy(chargement = false, erreur = e.messageLisible()) }
            }
        }
    }

    /** Attend la fin des écritures lancées quand la fiche a quitté l'écran. */
    private suspend fun attendreLesEcritures(fiche: ModelesDeFiche) {
        var revision: Long
        var essais = 0
        do {
            revision = fiche.donnees.revision
            delay(PAUSE_ECRITURE)
        } while (essais++ < ESSAIS_ECRITURE && (fiche.detail.enregistrementsEnCours || fiche.donnees.revision != revision))
    }

    /** Vrai si le refus [e] met fin à l'épreuve sur ce poste. */
    private fun finDuPoste(e: ApiException): Boolean {
        val enregistree = _ecran.value.epreuve?.savedAt
        val texte = when (e.code) {
            "exam_candidate_disconnected" ->
                if (remiseSansReponse) translate("epreuve.remiseAVerifier") else e.messageLisible()
            "exam_closed" -> when {
                // À l'entrée, le refus se lit à côté du code
                memoire.jeton == null -> return false
                enregistree == null -> translate("epreuve.terminee")
                else -> translate("epreuve.terminee.ramassee", dateHeureIsoLisible(enregistree))
            }
            else -> return false
        }
        finir(texte, rendue = false)
        return true
    }

    private fun finir(texte: String, rendue: Boolean, codeDeRelecture: String? = null) {
        memoire.jeton = null
        // Rien de la copie ne reste sur un poste que le suivant utilisera
        _ecran.value = EcranEpreuve(PhaseEpreuve.FINIE, message = texte, rendue = rendue, codeDeRelecture = codeDeRelecture)
    }

    private companion object {
        const val TAG = "EpreuveViewModel"
        val PAUSE_ECRITURE = 300.milliseconds
        const val ESSAIS_ECRITURE = 20
    }
}
