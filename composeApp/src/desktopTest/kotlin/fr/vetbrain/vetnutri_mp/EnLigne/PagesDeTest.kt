package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Sync.ECART_RECEPTIONS_MS
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import fr.vetbrain.vetnutri_mp.ViewModel.SessionWebViewModel
import io.ktor.client.HttpClient
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Conteneur d'une page du navigateur, avant la connexion. */
internal fun FauxServeur.conteneur(http: HttpClient = client()) = ConteneurWeb(http, "http://serveur.test")

/** Page connectée, espace lu : rien n'est gardé d'une page à l'autre. */
internal suspend fun FauxServeur.page(http: HttpClient = client()): ConteneurWeb = conteneur(http).also {
    it.api.connecter("veto@test.invalid", "secret")
    it.magasin.charger(espace)
}

/** Nombre d'envois de lignes reçus. */
internal fun FauxServeur.nombreEnvois() = requetes.count { it == "POST /workspaces/$espace/sync" }

internal suspend fun ConteneurWeb.synchronisation(
    scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
    ecartReceptionsMs: Long = ECART_RECEPTIONS_MS
): SynchronisationEnLigne {
    val profil = api.profil()
    return SynchronisationEnLigne(base, profil, profil.workspaces.single(), scope, api, ecartReceptionsMs)
}

internal suspend fun ConteneurWeb.animal(id: String): AnimalEv =
    assertNotNull(animaux.getAnimalById(id), "animal $id")

internal suspend fun ConteneurWeb.consultation(id: String): ConsultationEv =
    assertNotNull(consultations.getConsultationById(id), "consultation $id")

internal suspend fun ConteneurWeb.aliment(id: String): AlimentEv =
    assertNotNull(aliments.getFoodById(id), "aliment $id")

/** Ajoute une ligne à la ration (g). */
internal fun Ration.ajouter(aliment: String, quantite: Double) {
    alimentMutableList +=
        AlimentRation(uuidUnif = aliment, refAlimUnif = aliment, refRation = uuid, quantite = quantite)
}

internal fun ConteneurWeb.session(finDeSession: suspend () -> Unit = {}) =
    SessionWebViewModel(api, magasin, Dispatchers.Unconfined, finDeSession)

/** Attend que la session soit dans l'état [T] et vérifie [condition]. */
internal suspend inline fun <reified T : EtatSessionWeb> SessionWebViewModel.attendreEtat(
    crossinline condition: (T) -> Boolean = { true }
): T {
    var atteint: T? = null
    attendre("session : état ${T::class.simpleName} voulu non atteint") {
        atteint = (etat.value as? T)?.takeIf { condition(it) }
        atteint != null
    }
    return assertNotNull(atteint)
}

/** Connexion au seul espace du compte, ouvert aussitôt. */
internal suspend fun SessionWebViewModel.ouvrirEspace(): EtatSessionWeb.EspaceOuvert {
    connecter("veto@test.invalid", "secret", "")
    return attendreEtat()
}
