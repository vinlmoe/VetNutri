package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Recherche.ChampsProgramme
import fr.vetbrain.vetnutri_mp.Recherche.DocumentProgramme
import fr.vetbrain.vetnutri_mp.Recherche.FichierProgramme
import fr.vetbrain.vetnutri_mp.Recherche.InclusionSuivie
import fr.vetbrain.vetnutri_mp.Recherche.ProgrammeRecherche
import fr.vetbrain.vetnutri_mp.Recherche.ProgrammesAnimal
import fr.vetbrain.vetnutri_mp.Recherche.ServiceProgrammes
import fr.vetbrain.vetnutri_mp.Recherche.ServiceProgrammesAdmin
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate

private const val JOURNAL = "Programmes"

/** Programmes de recherche sur la fiche d'un animal. */
data class EcranProgrammesAnimal(
        val chargement: Boolean = false,
        /** null : pas lus, ou rien à montrer (sans compte, serveur d'une version antérieure). */
        val etat: ProgrammesAnimal? = null,
        /** Programme dont le détail est ouvert. */
        val consulte: ProgrammeRecherche? = null,
        /** Programme dont l'inclusion est en cours de saisie. */
        val aInclure: ProgrammeRecherche? = null,
        /** Document lu, à enregistrer par la vue. */
        val fichier: FichierProgramme? = null,
        val message: String? = null,
        val erreur: String? = null
)

/** Inclusion de l'animal [animalId] dans les programmes de recherche, depuis sa fiche. */
class ProgrammesAnimalViewModel(
        fournisseur: suspend () -> ServiceProgrammes?,
        private val animalId: String,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ServeurViewModel<ServiceProgrammes, EcranProgrammesAnimal>(
        EcranProgrammesAnimal(), JOURNAL, fournisseur, dispatcher
) {
    override fun EcranProgrammesAnimal.enCours() = copy(chargement = true, erreur = null, message = null)
    override fun EcranProgrammesAnimal.echec(e: Exception) =
            copy(erreur = translate("commun.actionImpossible", e.messageLisible()))
    override fun EcranProgrammesAnimal.termine() = copy(chargement = false)

    private suspend fun lire(s: ServiceProgrammes) {
        val etat = siPresente { s.programmes(animalId) }
        _ecran.update { it.copy(etat = etat) }
    }

    fun charger(): Job = action { lire(it) }

    fun consulter(programme: ProgrammeRecherche?) = _ecran.update { it.copy(consulte = programme, erreur = null) }

    fun preparerInclusion(programme: ProgrammeRecherche?) =
            _ecran.update { it.copy(aInclure = programme, consulte = null, erreur = null) }

    /** Inclut l'animal dans le programme ouvert ; la vue a vérifié que chaque critère est coché. */
    fun inclure(dateConsentement: LocalDate?): Job {
        val programme = _ecran.value.aInclure ?: return rienAFaire()
        return action { s ->
            try {
                s.inclure(programme, animalId, dateConsentement?.toString())
            } catch (e: ApiException) {
                // Critères cochés sur un texte dépassé : la saisie est à refaire sur le nouveau
                if (e.code == "program_changed" || e.code == "program_closed") {
                    _ecran.update { it.copy(aInclure = null) }
                    lire(s)
                }
                throw e
            }
            lire(s)
            _ecran.update { it.copy(aInclure = null, message = translate("programme.inclus.fait", programme.title)) }
        }
    }

    fun retirer(programme: ProgrammeRecherche): Job = action { s ->
        s.retirer(programme.id, animalId)
        lire(s)
        _ecran.update { it.copy(message = translate("programme.retire.fait", programme.title)) }
    }

    fun ouvrirDocument(programme: ProgrammeRecherche, document: DocumentProgramme): Job = action { s ->
        val fichier = s.document(programme.id, document.id)
        _ecran.update { it.copy(fichier = fichier) }
    }

    fun fichierRemis() = _ecran.update { it.copy(fichier = null) }
}

/** Saisie d'un programme ; les critères s'écrivent un par ligne. [id] null : nouveau programme. */
data class SaisieProgramme(
        val id: String? = null,
        val version: Int = 1,
        val titre: String = "",
        val description: String = "",
        val contact: String = "",
        val especes: Set<String> = emptySet(),
        val inclusion: String = "",
        val exclusion: String = "",
        val consentement: Boolean = true,
        val objectif: String = ""
) {
    /** Clé du premier champ à corriger, ou null. */
    fun erreur(): String? = when {
        titre.isBlank() -> "programme.erreur.titre"
        description.isBlank() -> "programme.erreur.description"
        contact.isBlank() -> "programme.erreur.contact"
        especes.isEmpty() -> "programme.erreur.especes"
        lignes(inclusion).isEmpty() -> "programme.erreur.criteres"
        maxOf(lignes(inclusion).size, lignes(exclusion).size) > 30 -> "programme.erreur.tropDeCriteres"
        objectif.isNotBlank() && (objectif.toIntOrNull() ?: 0) !in 1..1_000_000 -> "programme.erreur.objectif"
        else -> null
    }

    fun champs() = ChampsProgramme(
            titre.trim(), description.trim(), contact.trim(), especes.toList(), lignes(inclusion), lignes(exclusion),
            consentement, objectif.toIntOrNull()
    )

    companion object {
        private fun lignes(texte: String) = texte.lines().map { it.trim() }.filter { it.isNotEmpty() }

        fun de(p: ProgrammeRecherche) = SaisieProgramme(
                p.id, p.version, p.title, p.description, p.contact, p.species.toSet(),
                p.inclusionCriteria.joinToString("\n"), p.exclusionCriteria.joinToString("\n"),
                p.consentRequired, p.targetInclusions?.toString().orEmpty()
        )
    }
}

/** Programmes de recherche dans l'administration du site. */
data class EcranProgrammesAdmin(
        val chargement: Boolean = false,
        val programmes: List<ProgrammeRecherche>? = null,
        /** Serveur d'une version antérieure, ou migration pas encore appliquée. */
        val absent: Boolean = false,
        val saisie: SaisieProgramme? = null,
        /** Programme dont les documents sont ouverts. */
        val documentsDe: String? = null,
        /** Programme dont le suivi est ouvert, et ses inclusions. */
        val suivi: Pair<ProgrammeRecherche, List<InclusionSuivie>>? = null,
        val fichier: FichierProgramme? = null,
        val message: String? = null,
        val erreur: String? = null
)

/** Programmes décrits par l'administrateur : texte, critères, documents, ouverture et suivi. */
class ProgrammesAdminViewModel(
        fournisseur: suspend () -> ServiceProgrammesAdmin?,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ServeurViewModel<ServiceProgrammesAdmin, EcranProgrammesAdmin>(
        EcranProgrammesAdmin(), JOURNAL, fournisseur, dispatcher
) {
    override fun EcranProgrammesAdmin.enCours() = copy(chargement = true, erreur = null, message = null)
    override fun EcranProgrammesAdmin.echec(e: Exception) =
            copy(erreur = translate("commun.actionImpossible", e.messageLisible()))
    override fun EcranProgrammesAdmin.termine() = copy(chargement = false)

    private suspend fun lire(s: ServiceProgrammesAdmin) {
        val programmes = siPresente { s.programmes() }
        _ecran.update { it.copy(programmes = programmes, absent = programmes == null) }
    }

    fun charger(): Job = action { lire(it) }

    fun saisir(saisie: SaisieProgramme?) = _ecran.update { it.copy(saisie = saisie, erreur = null) }

    fun enregistrer(): Job {
        val saisie = _ecran.value.saisie?.takeIf { it.erreur() == null } ?: return rienAFaire()
        return action { s ->
            s.enregistrer(saisie.id, saisie.version, saisie.champs())
            lire(s)
            _ecran.update { it.copy(saisie = null, message = translate("programme.enregistre", saisie.titre.trim())) }
        }
    }

    fun changerEtat(programme: ProgrammeRecherche, etat: String): Job = action { s ->
        s.changerEtat(programme.id, etat)
        lire(s)
    }

    fun supprimer(programme: ProgrammeRecherche): Job = action { s ->
        s.supprimer(programme.id)
        lire(s)
    }

    fun ouvrirDocuments(programme: ProgrammeRecherche?) =
            _ecran.update { it.copy(documentsDe = programme?.id, erreur = null) }

    /** Joint le PDF choisi ([pdf] en base64) au programme [id]. */
    fun ajouterDocument(id: String, nature: String, titre: String, pdf: String): Job {
        // Quatre caractères de base64 pour trois octets
        if (pdf.length / 4L * 3 > DocumentProgramme.TAILLE_MAX) {
            _ecran.update { it.copy(erreur = translate("programme.document.tropLourd")) }
            return rienAFaire()
        }
        return action { s ->
            s.ajouterDocument(id, nature, titre.trim(), pdf)
            lire(s)
        }
    }

    fun retirerDocument(id: String, document: DocumentProgramme): Job = action { s ->
        s.retirerDocument(id, document.id)
        lire(s)
    }

    fun ouvrirDocument(id: String, document: DocumentProgramme): Job = action { s ->
        val fichier = s.document(id, document.id)
        _ecran.update { it.copy(fichier = fichier) }
    }

    fun fichierRemis() = _ecran.update { it.copy(fichier = null) }

    fun suivre(programme: ProgrammeRecherche): Job = action { s ->
        val inclusions = s.inclusions(programme.id)
        _ecran.update { it.copy(suivi = programme to inclusions) }
    }

    fun fermerSuivi() = _ecran.update { it.copy(suivi = null) }
}
