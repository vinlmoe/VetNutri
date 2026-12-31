package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Compte.CoordonneesEspace
import fr.vetbrain.vetnutri_mp.Compte.IdentiteEspace
import fr.vetbrain.vetnutri_mp.Compte.ServiceIdentiteEspace
import fr.vetbrain.vetnutri_mp.Export.IdentiteDocuments
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update

/** État de la section « Identité » d'un espace. */
data class EcranIdentiteEspace(
        val identite: IdentiteEspace? = null,
        val chargement: Boolean = false,
        val message: String? = null,
        val erreur: String? = null
)

/**
 * Coordonnées et logo d'un espace (en-tête des comptes rendus et ordonnances), modifiés par son
 * responsable. [espaceOuvert] : l'en-tête des documents de cette page suit aussitôt.
 */
class IdentiteEspaceViewModel(
        private val espaceId: String,
        fournisseur: suspend () -> ServiceIdentiteEspace?,
        private val espaceOuvert: Boolean,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ServeurViewModel<ServiceIdentiteEspace, EcranIdentiteEspace>(
        EcranIdentiteEspace(), "IdentiteEspace", fournisseur, dispatcher
) {
    override fun EcranIdentiteEspace.enCours() = copy(chargement = true, erreur = null, message = null)
    override fun EcranIdentiteEspace.echec(e: Exception) = copy(erreur = e.message ?: translate("membres.erreur"))
    override fun EcranIdentiteEspace.termine() = copy(chargement = false)

    private fun retenir(identite: IdentiteEspace, message: String? = null) {
        _ecran.update { it.copy(identite = identite, message = message) }
        if (espaceOuvert) IdentiteDocuments.courante = identite.pourDocuments()
    }

    /** Relit les coordonnées et le logo de l'espace. */
    fun charger(): Job = action { s -> retenir(s.identite(espaceId)) }

    /** Enregistre les coordonnées ; les clés que cette version ne connaît pas sont gardées. */
    fun enregistrer(coordonnees: CoordonneesEspace): Job = action { s ->
        val enregistree = s.modifierCoordonnees(espaceId, coordonnees, _ecran.value.identite?.brut)
        retenir(enregistree, translate("espace.identite.enregistree"))
    }

    /** Logo choisi par [choisir] (base64 d'une image PNG ou JPEG ; null : choix annulé). */
    fun choisirLogo(choisir: suspend () -> String?): Job = action { s ->
        val base64 = choisir() ?: return@action
        val logo = s.poserLogo(espaceId, base64)
        _ecran.value.identite?.let { retenir(it.copy(logo = logo), translate("espace.identite.logoPose")) }
    }

    /** Retire le logo : les documents gardent les coordonnées seules. */
    fun retirerLogo(): Job = action { s ->
        s.retirerLogo(espaceId)
        _ecran.value.identite?.let { retenir(it.copy(logo = null), translate("espace.identite.logoRetire")) }
    }
}
