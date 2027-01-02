package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesPublic
import fr.vetbrain.vetnutri_mp.AccesPublics.DUREE_ACCES_PUBLIC_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.FinDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.QrCodesDuLivre
import fr.vetbrain.vetnutri_mp.AccesPublics.ServiceAccesPublics
import fr.vetbrain.vetnutri_mp.AccesPublics.lienDAccesPublic
import fr.vetbrain.vetnutri_mp.Data.ChoixFichePublique
import fr.vetbrain.vetnutri_mp.Data.EnonceEtCorrige
import fr.vetbrain.vetnutri_mp.Data.enonceDesValeurs
import fr.vetbrain.vetnutri_mp.Data.preparerFichePublique
import fr.vetbrain.vetnutri_mp.Data.sansValeurs
import fr.vetbrain.vetnutri_mp.Data.separerCorrige
import fr.vetbrain.vetnutri_mp.Export.exporterZip
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** État des accès publics du compte, commun à la fiche animal et à l'écran des cas. */
data class EcranAccesPublics(
    /** Le compte peut ouvrir un accès public. */
    val peutCreer: Boolean = false,
    /** Le compte peut publier un livre, accès sans date de fin : administrateur du site. */
    val livres: Boolean = false,
    val acces: List<AccesPublic> = emptyList(),
    val enCours: Boolean = false,
    val message: String? = null,
    val erreur: String? = null,
    /** Accès où une fiche vient d'être mise : code et lien à donner. */
    val publie: AccesPublic? = null
) {
    /** Onglet de gestion : pour qui peut créer, ou a encore des accès (rôle perdu depuis). */
    val visible: Boolean get() = peutCreer || acces.isNotEmpty()
}

/** Ce que les étudiants voient de la réponse de l'enseignant (rations, compte rendu, ordonnance). */
enum class ReponseMontree {
    /** L'énoncé seul : la réponse n'est pas envoyée. */
    JAMAIS,

    /** L'énoncé d'abord ; le serveur garde le corrigé jusqu'à « Montrer les corrigés ». */
    APRES,
    TOUT_DE_SUITE
}

/** Ce que l'enseignant a choisi dans le dialogue de la fiche animal. */
data class DemandeAccesPublic(
    /** Accès existant où ranger la fiche ; null : un nouvel accès ([titre], [consigne], [fin]). */
    val accesId: String? = null,
    val titre: String = "",
    val consigne: String = "",
    val fin: FinDAcces = DUREE_ACCES_PUBLIC_PAR_DEFAUT,
    val titreFiche: String,
    val animalId: String,
    /** Consultations montrées ; null : toutes. */
    val consultations: Set<String>? = null,
    val reponse: ReponseMontree = ReponseMontree.APRES,
    /** L'étudiant reçoit une fiche sans valeurs, et la remplit d'après cet énoncé ; sans effet si la réponse se voit. */
    val enonceARemplir: String? = null
)

/**
 * Accès publics de l'enseignant (fiches lues sans compte : travaux pratiques et dirigés, livre). Un seul
 * modèle pour l'application : la fiche animal y range une fiche, l'écran des cas les gère.
 */
class AccesPublicsViewModel(
    private val fournisseur: suspend () -> ServiceAccesPublics?,
    val site: () -> String,
    dispatcher: CoroutineDispatcher = AppDispatchers.Main,
    /** Écrit l'archive (boîte « Enregistrer sous » ou téléchargement) ; faux : abandonné. */
    private val enregistrerZip: suspend (contenu: ByteArray, nomFichier: String) -> Boolean = ::exporterZip
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _ecran = MutableStateFlow(EcranAccesPublics())
    val ecran: StateFlow<EcranAccesPublics> = _ecran.asStateFlow()

    /** Lien de l'accès ou, avec [fiche], celui qui l'ouvre directement. */
    fun lien(acces: AccesPublic, fiche: FicheDAcces? = null): String =
        lienDAccesPublic(site(), acces.code, fiche?.number?.takeIf { it > 0 })

    /** Relit les accès sans rien montrer d'une panne ; sans session, ou serveur antérieur : rien. */
    fun charger(): Job = viewModelScope.launch {
        try {
            val lus = fournisseur()?.mesAcces()
            _ecran.update {
                it.copy(
                    peutCreer = lus?.canCreate == true, livres = lus?.books == true, acces = lus?.accesses.orEmpty()
                )
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.d("AccesPublics", "Accès publics non lus : ${e.message}")
        }
    }

    /** Une seule action à la fois : null si une autre est en cours. */
    private fun action(message: String? = null, bloc: suspend (ServiceAccesPublics) -> Unit): Job? {
        if (_ecran.value.enCours) return null
        _ecran.update { it.copy(enCours = true, erreur = null, message = null) }
        return viewModelScope.launch {
            try {
                bloc(fournisseur() ?: throw IllegalStateException(translate("cas.sansCompte")))
                if (message != null) _ecran.update { it.copy(message = message) }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(erreur = e.messageLisible()) }
            } finally {
                _ecran.update { it.copy(enCours = false) }
            }
        }
    }

    /** Remplace l'accès de même identifiant ; un nouvel accès passe en tête. */
    private fun remplacer(acces: AccesPublic) = _ecran.update { e ->
        val connu = e.acces.any { it.id == acces.id }
        e.copy(acces = if (connu) e.acces.map { if (it.id == acces.id) acces else it } else listOf(acces) + e.acces)
    }

    fun creer(titre: String, consigne: String, fin: FinDAcces): Job? =
        action(translate("tp.cree")) { remplacer(it.creer(titre, consigne, fin)) }

    /**
     * Range la fiche dans un accès. Elle est préparée (réduite, anonymisée) avant tout envoi ; si le
     * serveur la refuse, l'accès créé pour elle est retiré : aucun accès vide ne reste derrière.
     */
    fun publier(demande: DemandeAccesPublic, exporter: suspend () -> String): Job? = action { s ->
        val complet = preparerFichePublique(exporter(), ChoixFichePublique(demande.consultations))
        suspend fun ranger(accesId: String) =
            s.mettreFiche(
                accesId, demande.titreFiche, demande.animalId, complet, demande.reponse, demande.enonceARemplir
            )

        val acces = if (demande.accesId != null) {
            ranger(demande.accesId)
        } else {
            val nouveau = s.creer(demande.titre, demande.consigne, demande.fin)
            try {
                ranger(nouveau.id)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                retirerAccesVide(s, nouveau)
                throw e
            }
        }
        remplacer(acces)
        _ecran.update { it.copy(publie = acces) }
    }

    /** Range dans un accès la fiche publique [complet], avec sa réponse, comme [reponse] le demande. */
    private suspend fun ServiceAccesPublics.mettreFiche(
        accesId: String,
        titre: String,
        animalId: String?,
        complet: String,
        reponse: ReponseMontree,
        enonceARemplir: String? = null
    ): AccesPublic {
        if (reponse == ReponseMontree.TOUT_DE_SUITE) return mettreFiche(accesId, titre, animalId, complet)
        // Fiche à remplir : les valeurs sont déjà une partie de la réponse, même sans ration proposée
        val parties = if (enonceARemplir == null) separerCorrige(complet)
        else EnonceEtCorrige(sansValeurs(complet, enonceARemplir), complet)
        val corrige = parties.corrige.takeIf { reponse == ReponseMontree.APRES }
        return mettreFiche(accesId, titre, animalId, parties.enonce, corrige)
    }

    /** Énoncé proposé pour une fiche donnée sans ses valeurs ; null s'il n'a pas pu être écrit. */
    suspend fun proposerEnonce(consultations: Set<String>, exporter: suspend () -> String): String? =
        lireOuNull("AccesPublics", "Énoncé non proposé") {
            enonceDesValeurs(preparerFichePublique(exporter(), ChoixFichePublique(consultations)))
        }

    /**
     * Range aussi dans [cible] une [fiche] de [source], sans la préparer de nouveau : un corrigé de livre sert à un TD
     * (l'énoncé d'abord, le corrigé gardé à part), celui d'un TD sert à un livre (le corrigé se lit tout de suite).
     * Une copie du même animal déjà dans [cible] est remplacée.
     */
    fun reutiliser(source: AccesPublic, fiche: FicheDAcces, cible: AccesPublic): Job? =
        action(translate("tp.reutiliser.fait", fiche.title, cible.title)) { s ->
            val lue = s.maFiche(source.id, fiche.id)
            val corrige = lue.correction
            remplacer(
                when {
                    cible.book -> s.mettreFiche(cible.id, lue.title, lue.animalId, corrige ?: lue.content)
                    // D'un TD à l'autre, l'énoncé reste tel quel : la fiche peut être à remplir
                    corrige != null -> s.mettreFiche(cible.id, lue.title, lue.animalId, lue.content, corrige)
                    else -> s.mettreFiche(cible.id, lue.title, lue.animalId, lue.content, ReponseMontree.APRES)
                }
            )
        }

    /** Montre les corrigés gardés à part (la séance est finie), ou les cache de nouveau. */
    fun montrerCorriges(acces: AccesPublic, montrer: Boolean): Job? =
        action(translate(if (montrer) "tp.corriges.montres" else "tp.corriges.caches", acces.title)) {
            remplacer(it.modifier(acces.id, corrigesMontres = montrer))
        }

    /** Supprime l'accès créé pour une fiche refusée ; à défaut, le montre dans la liste. */
    private suspend fun retirerAccesVide(service: ServiceAccesPublics, acces: AccesPublic) {
        try {
            // Un livre ouvert ne se supprime pas
            if (acces.protege) service.modifier(acces.id, ferme = true)
            service.supprimer(acces.id)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("AccesPublics", "Accès vide non supprimé : ${e.message}")
            remplacer(acces)
        }
    }

    fun modifier(acces: AccesPublic, titre: String, consigne: String, fin: FinDAcces?): Job? =
        action(translate("tp.enregistre")) { remplacer(it.modifier(acces.id, titre, consigne, fin)) }

    fun fermer(acces: AccesPublic): Job? =
        action(translate("tp.ferme.fait", acces.title)) { remplacer(it.modifier(acces.id, ferme = true)) }

    /** Rouvre un accès fermé ; échu : pour la durée [fin]. */
    fun rouvrir(acces: AccesPublic, fin: FinDAcces = DUREE_ACCES_PUBLIC_PAR_DEFAUT): Job? =
        action(translate("tp.rouvert.fait", acces.title)) { s ->
            // Fermé puis échu : rouvrir sans prolonger ne le rendrait pas lisible
            val rouvert = s.modifier(acces.id, ferme = false)
            remplacer(if (rouvert.ouvert) rouvert else s.modifier(acces.id, fin = fin))
        }

    fun nouveauCode(acces: AccesPublic): Job? =
        action(translate("tp.code.change")) { remplacer(it.nouveauCode(acces.id)) }

    fun supprimer(acces: AccesPublic): Job? = action(translate("tp.supprime.fait", acces.title)) { s ->
        s.supprimer(acces.id)
        _ecran.update { e -> e.copy(acces = e.acces.filter { it.id != acces.id }) }
    }

    fun retirerFiche(acces: AccesPublic, ficheId: String): Job? =
        action(translate("tp.fiche.retiree")) { remplacer(it.retirerFiche(acces.id, ficheId)) }

    /** Enregistre les QR codes et les liens d'un livre, à donner à l'imprimeur ([QrCodesDuLivre]). */
    fun exporterQrCodes(livre: AccesPublic): Job? = action { _ ->
        if (enregistrerZip(QrCodesDuLivre.archive(livre, site()), "qr-codes-livre.zip")) {
            _ecran.update { it.copy(message = translate("tp.livre.qr.exportes")) }
        }
    }

    /** Dialogue ouvert ou refermé : rien ne reste du précédent. */
    fun oublierResultat() = _ecran.update { it.copy(publie = null, erreur = null, message = null) }
}
