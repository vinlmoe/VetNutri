package fr.vetbrain.vetnutri_mp

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sélecteurs de documents d'Android, pour les fonctions `suspend` communes. Un lanceur s'enregistre avant
 * que l'activité démarre : [inscrire] est appelé par `MainActivity.onCreate`, jamais depuis un composable.
 */
internal object SelecteursFichiers {
    /** Certains fournisseurs présentent un fichier .json comme du texte ou des octets quelconques. */
    private val TYPES_JSON = arrayOf("application/json", "text/plain", "application/octet-stream")
    private val TYPES_IMAGE = arrayOf("image/png", "image/jpeg")
    private const val TYPE_CSV = "text/csv"
    private const val TYPE_PDF = "application/pdf"

    private val document = Selecteur(ActivityResultContracts.OpenDocument())
    private val documents = Selecteur(ActivityResultContracts.OpenMultipleDocuments())
    private val csv = Selecteur(ActivityResultContracts.GetContent())

    // Un sélecteur par type enregistré : avec application/json, le système ajouterait « .json » au nom d'un ZIP
    private val destinationJson = Selecteur(ActivityResultContracts.CreateDocument("application/json"))
    private val destinationZip = Selecteur(ActivityResultContracts.CreateDocument("application/zip"))
    private val destinationPdf = Selecteur(ActivityResultContracts.CreateDocument(TYPE_PDF))
    private val destinationCsv = Selecteur(ActivityResultContracts.CreateDocument(TYPE_CSV))
    private val destinationTexte = Selecteur(ActivityResultContracts.CreateDocument("text/plain"))
    private val tous = listOf(
            document, documents, csv, destinationJson, destinationZip, destinationPdf, destinationCsv, destinationTexte
    )

    private var inscrite: ComponentActivity? = null

    fun inscrire(activite: ComponentActivity) {
        inscrite = activite
        tous.forEach { it.inscrire(activite) }
    }

    /** [definitif] : activité fermée ; sinon (rotation), l'activité recréée reçoit la réponse attendue. */
    fun desinscrire(activite: ComponentActivity, definitif: Boolean) {
        // L'activité rouverte s'inscrit parfois avant la destruction de l'ancienne
        if (inscrite !== activite) return
        inscrite = null
        tous.forEach { it.desinscrire(definitif) }
    }

    // Choix d'un document : null, ou liste vide, si l'utilisateur annule

    suspend fun choisirJson(): Uri? = document.choisir(TYPES_JSON)
    suspend fun choisirPlusieursJson(): List<Uri> = documents.choisir(TYPES_JSON)
    suspend fun choisirImage(): Uri? = document.choisir(TYPES_IMAGE)
    suspend fun choisirPdf(): Uri? = document.choisir(arrayOf(TYPE_PDF))
    suspend fun choisirCsv(): Uri? = csv.choisir(TYPE_CSV)
    suspend fun enregistrerJson(nom: String): Uri? = destinationJson.choisir(nom)
    suspend fun enregistrerZip(nom: String): Uri? = destinationZip.choisir(nom)
    suspend fun enregistrerPdf(nom: String): Uri? = destinationPdf.choisir(nom)
    suspend fun enregistrerCsv(nom: String): Uri? = destinationCsv.choisir(nom)
    suspend fun enregistrerTexte(nom: String): Uri? = destinationTexte.choisir(nom)
}

/** Un sélecteur du système et la demande qui attend sa réponse. */
private class Selecteur<E, S>(private val contrat: ActivityResultContract<E, S>) {
    private var lanceur: ActivityResultLauncher<E>? = null
    private var attente: CompletableDeferred<S>? = null

    fun inscrire(activite: ComponentActivity) {
        lanceur = activite.registerForActivityResult(contrat) { attente?.complete(it) }
    }

    fun desinscrire(definitif: Boolean) {
        lanceur = null
        if (definitif) attente?.cancel()
    }

    suspend fun choisir(entree: E): S = withContext(Dispatchers.Main) {
        check(attente == null) { translate("fichier.selectionOuverte") }
        val pret = checkNotNull(lanceur) { translate("fichier.selecteurIndisponible") }
        val reponse = CompletableDeferred<S>()
        attente = reponse
        try {
            pret.launch(entree)
            reponse.await()
        } finally {
            attente = null
        }
    }
}

/** Texte UTF-8 d'un document choisi. */
internal suspend fun lireTexte(uri: Uri): String = lireDocument(uri, "fichier.illisible").decodeToString()

/** Octets d'un document choisi ; [cleErreur] : message si le fournisseur ne l'ouvre pas. */
internal suspend fun lireDocument(uri: Uri, cleErreur: String): ByteArray = withContext(AppDispatchers.IO) {
    val flux = AndroidContext.appContext.contentResolver.openInputStream(uri) ?: error(translate(cleErreur))
    flux.use { it.readBytes() }
}

/**
 * Écrit [nom] dans le document que [choisir] fait désigner. Un échec est affiché, à ne pas confondre avec une
 * annulation. Vrai si le fichier est écrit.
 */
internal suspend fun enregistrerDocument(
        nom: String,
        choisir: suspend () -> Uri?,
        ecrire: (OutputStream) -> Unit
): Boolean = try {
    val uri = choisir()
    if (uri != null) {
        withContext(AppDispatchers.IO) {
            val flux = AndroidContext.appContext.contentResolver.openOutputStream(uri, "wt")
                    ?: error(translate("fichier.destinationFermee"))
            flux.use(ecrire)
        }
    }
    uri != null
} catch (e: Exception) {
    e.rethrowIfCancellation()
    UserErrors.report(translate("fichier.ecritureImpossible", nom, e.messageLisible()), e)
    false
}
