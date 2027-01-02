package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ChoixFichePublique
import fr.vetbrain.vetnutri_mp.Data.enonceDesValeurs
import fr.vetbrain.vetnutri_mp.Data.preparerFichePublique
import fr.vetbrain.vetnutri_mp.Data.sansValeurs
import fr.vetbrain.vetnutri_mp.Examens.QuestionExamen
import fr.vetbrain.vetnutri_mp.Examens.ServiceExamens
import fr.vetbrain.vetnutri_mp.Examens.SessionExamen
import fr.vetbrain.vetnutri_mp.Examens.SessionsExamen
import fr.vetbrain.vetnutri_mp.Examens.lienDExamen
import fr.vetbrain.vetnutri_mp.Examens.codesPersonnels
import fr.vetbrain.vetnutri_mp.Examens.lireListeEtudiants
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update

/** Fiches de la base de l'enseignant, d'où vient le cas donné aux étudiants. */
class CasDeLaBase(
    val animaux: suspend () -> List<AnimalEv>,
    val animal: suspend (id: String) -> AnimalEv?,
    val exporter: suspend (AnimalEv) -> String
)

data class EcranSession(
    val chargement: Boolean = false,
    val message: String? = null,
    val erreur: String? = null,
    /** Faux tant que le serveur n'a pas répondu. */
    val lue: Boolean = false,
    val session: SessionExamen? = null,
    /** Fiches proposées ; null : pas encore demandées. */
    val animaux: List<AnimalEv>? = null,
    /** Fiche choisie, avec ses consultations. */
    val animal: AnimalEv? = null
)

/** Session sans compte de l'examen [examenId] : cas, questions, code, étudiants autorisés et leur état. */
class SessionExamenViewModel(
    private val fournisseur: suspend () -> ServiceExamens?,
    private val ecoleId: String,
    private val examenId: String,
    private val cas: CasDeLaBase,
    private val site: () -> String,
    private val apresRamassage: () -> Unit = {},
    dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ServeurViewModel<ServiceExamens, EcranSession>(EcranSession(), "SessionExamen", fournisseur, dispatcher) {
    override fun EcranSession.enCours() = copy(chargement = true, erreur = null, message = null)
    override fun EcranSession.echec(e: Exception) = copy(erreur = translate("examens.erreur", e.messageLisible()))
    override fun EcranSession.termine() = copy(chargement = false)

    fun effacerMessage() = _ecran.update { it.copy(message = null, erreur = null) }

    fun lien(session: SessionExamen): String = lienDExamen(site(), session.code)

    fun codesPersonnels(session: SessionExamen): String = codesPersonnels(session.candidates, site())

    fun charger(): Job = action { s -> lire(s.sessions) }

    private suspend fun lire(s: SessionsExamen) {
        val session = s.session(ecoleId, examenId)
        _ecran.update { it.copy(session = session, lue = true) }
    }

    /** Relit l'état des postes sans rien montrer d'une panne passagère. */
    suspend fun suivre() {
        lireOuNull("SessionExamen", "État des postes non relu") { fournisseur()?.let { lire(it.sessions) } }
    }

    fun proposerAnimaux(): Job = action {
        val animaux = cas.animaux().sortedBy { it.nom.lowercase() }
        _ecran.update { it.copy(animaux = animaux, animal = null) }
    }

    fun choisirAnimal(id: String): Job = action {
        val animal = cas.animal(id)
        _ecran.update { it.copy(animal = animal) }
    }

    fun fermerChoix() = _ecran.update { it.copy(animaux = null, animal = null) }

    /**
     * Ajoute un cas, les [consultations] de [animal] : anonymisées, sans le corrigé, avec la ration actuelle. Avec
     * [enonceARemplir], la fiche part sans ses valeurs : l'étudiant les saisit d'après cet énoncé.
     */
    fun ajouterUnCas(
        animal: AnimalEv, titre: String, consultations: Set<String>, enonceARemplir: String? = null
    ): Job = action { s ->
        val fiche = preparer(animal, consultations)
        val contenu = if (enonceARemplir == null) fiche else sansValeurs(fiche)
        changer { s.sessions.ajouterUnCas(ecoleId, examenId, titre, contenu, enonceARemplir) }
        fermerChoix()
    }

    private suspend fun preparer(animal: AnimalEv, consultations: Set<String>): String = preparerFichePublique(
        cas.exporter(animal), ChoixFichePublique(consultations, avecCorrige = false, avecRationActuelle = true)
    )

    /** Énoncé proposé pour une fiche donnée sans ses valeurs ; null s'il n'a pas pu être écrit. */
    suspend fun proposerEnonce(animal: AnimalEv, consultations: Set<String>): String? =
        lireOuNull("SessionExamen", "Énoncé non proposé") { enonceDesValeurs(preparer(animal, consultations)) }

    fun demanderLesRations(nombre: Int): Job =
        action { s -> changer { s.sessions.demanderLesRations(ecoleId, examenId, nombre) } }

    /** Cas de chaque étudiant ; 0 : tous. */
    fun donnerDesCas(nombre: Int): Job =
        action { s -> changer { s.sessions.donnerDesCas(ecoleId, examenId, nombre) } }

    /** Départ individuel : [minutes] pour composer ; 0 : tous ensemble. */
    fun fixerLaDuree(minutes: Int): Job =
        action { s -> changer { s.sessions.fixerLaDuree(ecoleId, examenId, minutes) } }

    fun retirerUnCas(casId: String): Job = action { s -> changer { s.sessions.retirerUnCas(ecoleId, examenId, casId) } }

    /** Ajoute [question], ou remplace celle de même identifiant. */
    fun enregistrer(question: QuestionExamen): Job = poser { liste ->
        if (liste.any { it.id == question.id }) liste.map { if (it.id == question.id) question else it }
        else liste + question
    }

    fun retirerLaQuestion(id: String): Job = poser { liste -> liste.filterNot { it.id == id } }

    /** Avance la question d'un rang. */
    fun monter(id: String): Job = poser { liste ->
        val rang = liste.indexOfFirst { it.id == id }
        if (rang <= 0) liste
        else liste.toMutableList().apply { add(rang - 1, removeAt(rang)) }
    }

    private fun poser(changement: (List<QuestionExamen>) -> List<QuestionExamen>): Job = action { s ->
        val questions = changement(ecran.value.session?.questions.orEmpty())
        changer { s.sessions.poserLesQuestions(ecoleId, examenId, questions) }
    }

    private suspend fun changer(ecriture: suspend () -> SessionExamen) {
        val session = ecriture()
        _ecran.update { it.copy(session = session, lue = true) }
    }

    fun nouveauCode(): Job = action { s -> changer { s.sessions.nouveauCode(ecoleId, examenId) } }

    fun ajouter(liste: String): Job = action { s ->
        val etudiants = lireListeEtudiants(liste)
        if (etudiants.isEmpty()) return@action
        changer { s.sessions.ajouter(ecoleId, examenId, etudiants) }
        _ecran.update { it.copy(message = translate("epreuve.liste.ajoutes", etudiants.size.toString())) }
    }

    fun retirer(etudiantId: String): Job =
        action { s -> changer { s.sessions.retirer(ecoleId, examenId, etudiantId) } }

    fun autoriser(etudiantId: String): Job =
        action { s -> changer { s.sessions.autoriser(ecoleId, examenId, etudiantId) } }

    fun donnerDuTemps(etudiantId: String, minutes: Int): Job =
        action { s -> changer { s.sessions.donnerDuTemps(ecoleId, examenId, etudiantId, minutes) } }

    fun ramasser(): Job = action { s ->
        val nombre = s.sessions.ramasser(ecoleId, examenId)
        lire(s.sessions)
        _ecran.update { it.copy(message = translate("epreuve.ramassees", nombre.toString())) }
        if (nombre > 0) apresRamassage()
    }
}
