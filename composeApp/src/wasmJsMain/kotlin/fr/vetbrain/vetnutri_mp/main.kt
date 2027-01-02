package fr.vetbrain.vetnutri_mp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import fr.vetbrain.vetnutri_mp.AccesPublics.ANCRE_ACCES_PUBLIC
import fr.vetbrain.vetnutri_mp.AccesPublics.ANCRE_MES_TD
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeDeTdRecu
import fr.vetbrain.vetnutri_mp.AccesPublics.LecteurAccesPublic
import fr.vetbrain.vetnutri_mp.Cas.LienRecuParLAdresse
import fr.vetbrain.vetnutri_mp.Components.ConnexionNavigateur
import fr.vetbrain.vetnutri_mp.EnLigne.ConteneurWeb
import fr.vetbrain.vetnutri_mp.EnLigne.InstantaneNavigateur
import fr.vetbrain.vetnutri_mp.Essai.GalerieGraphique
import fr.vetbrain.vetnutri_mp.Essai.galerieDemandee
import fr.vetbrain.vetnutri_mp.Examens.ANCRE_EXAMEN
import fr.vetbrain.vetnutri_mp.Examens.PosteExamen
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.RessourcesWeb
import fr.vetbrain.vetnutri_mp.Modules.OutilEnLigne
import fr.vetbrain.vetnutri_mp.Modules.PolicesFigures
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.AvertissementFermeture
import fr.vetbrain.vetnutri_mp.Utils.MemoireDeLOnglet
import fr.vetbrain.vetnutri_mp.Utils.accesPublicDemande
import fr.vetbrain.vetnutri_mp.Utils.ancreDeLaPage
import fr.vetbrain.vetnutri_mp.Utils.confirmerFermeture
import fr.vetbrain.vetnutri_mp.Utils.copierLeTd
import fr.vetbrain.vetnutri_mp.Utils.corrigerSelectionDesChamps
import fr.vetbrain.vetnutri_mp.Utils.effacerAncreDeLaPage
import fr.vetbrain.vetnutri_mp.Utils.epreuveDemandee
import fr.vetbrain.vetnutri_mp.Utils.formulaireConnexionDeLaPage
import fr.vetbrain.vetnutri_mp.Utils.garderCodeDansLAdresse
import fr.vetbrain.vetnutri_mp.Utils.garderLaFrappeRapide
import fr.vetbrain.vetnutri_mp.Utils.garderLeClavierTactile
import fr.vetbrain.vetnutri_mp.Utils.langueDuNavigateur
import fr.vetbrain.vetnutri_mp.Utils.masquerAttente
import fr.vetbrain.vetnutri_mp.Utils.noterErreursDejaSignalees
import fr.vetbrain.vetnutri_mp.Utils.origineDuSite
import fr.vetbrain.vetnutri_mp.Utils.oublierLesTouchersPerdus
import fr.vetbrain.vetnutri_mp.Utils.quitterAccesPublic
import fr.vetbrain.vetnutri_mp.Utils.recadrerApresLeClavier
import fr.vetbrain.vetnutri_mp.Utils.rechargerSiLAccesPublicChange
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.retirerCadreImpression
import fr.vetbrain.vetnutri_mp.View.AppEpreuve
import fr.vetbrain.vetnutri_mp.View.AppVisiteur
import fr.vetbrain.vetnutri_mp.View.AppWeb
import fr.vetbrain.vetnutri_mp.ViewModel.EpreuveViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlin.js.Promise
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch

/** Contenu d'un fichier du site : texte, ou `Int8Array` si [enOctets] ; null s'il est absent ou illisible. */
private fun lireJs(adresse: String, enOctets: Boolean): Promise<JsAny?> = js(
        """fetch(adresse, { credentials: 'same-origin' })
        .then(r => !r.ok ? null : enOctets ? r.arrayBuffer().then(b => new Int8Array(b)) : r.text())
        .catch(() => null)"""
)

private fun tailleOctets(octets: JsAny): Int = js("octets.length")

private fun octetA(octets: JsAny, indice: Int): Byte = js("octets[indice]")

private suspend fun lireTexte(adresse: String): String? =
        lireJs(adresse, enOctets = false).await<JsAny?>()?.toString()

private suspend fun lireOctets(adresse: String): ByteArray? {
    val octets = lireJs(adresse, enOctets = true).await<JsAny?>() ?: return null
    return ByteArray(tailleOctets(octets)) { octetA(octets, it) }
}

/** Résultat de [lecture] ; null, noté au journal, si elle échoue : l'application s'ouvre sans ce [fichier]. */
private suspend fun <T> sansBloquer(fichier: String, lecture: suspend () -> T?): T? = try {
    lecture()
} catch (e: Exception) {
    e.rethrowIfCancellation()
    AppLog.w("main", "$fichier inutilisable", e)
    null
}

/**
 * Police de secours servie par le site : la police intégrée au moteur de dessin est un extrait de
 * Roboto sans les exposants ni les indices (kg⁰·⁷⁵, 10⁻³, H₂O), affichés en carrés sans elle.
 */
private const val POLICE_DE_SECOURS = "polices/Roboto-Regular.ttf"

/**
 * Point d'entrée de la version web : textes de l'interface, puis l'application dans l'élément
 * `vetnutri` de `index.html`. Aucune donnée n'est gardée sur le poste : la session est le cookie
 * du navigateur, les données sont relues sur le serveur à chaque ouverture.
 */
fun main() {
    corrigerSelectionDesChamps()
    garderLaFrappeRapide()
    oublierLesTouchersPerdus()
    garderLeClavierTactile()
    recadrerApresLeClavier()
    noterErreursDejaSignalees()
    confirmerFermeture { AvertissementFermeture.actif }
    MainScope().launch {
        chargerTextes()
        val police = sansBloquer(POLICE_DE_SECOURS) { lireOctets(POLICE_DE_SECOURS) }
        val ancre = ancreDeLaPage()
        rechargerSiLAccesPublicChange()
        // Visiteur sans compte (TP, TD) : sa page à la place de l'application. Ni conteneur, ni
        // connexion, ni espace n'existent dans cette page, même si le navigateur a une session.
        if (accesPublicDemande(ancre)) {
            val lecteur = LecteurAccesPublic(clientSansCompte(), origineDuSite())
            val code = ancre.substringAfter(ANCRE_ACCES_PUBLIC, "")
            monter(police) {
                AppVisiteur(
                        lecteur, code, onCode = ::garderCodeDansLAdresse, onQuitter = ::quitterAccesPublic,
                        onCopier = ::copierLeTd
                )
            }
            return@launch
        }
        // Étudiant en épreuve, sans compte : de même, rien d'autre que sa copie dans cette page
        if (epreuveDemandee(ancre)) {
            val poste = PosteExamen(clientSansCompte(), origineDuSite())
            monter(police) {
                AppEpreuve(
                        { EpreuveViewModel(poste, MemoireDeLOnglet, { InstantaneNavigateur.charger(it) }) },
                        codeInitial = ancre.substringAfter("$ANCRE_EXAMEN=", ""), onQuitter = ::quitterAccesPublic
                )
            }
            return@launch
        }
        if (galerieDemandee()) {
            monter(police) { GalerieGraphique() }
            return@launch
        }
        val conteneur = conteneurDeLaPage(ancre)
        // Connexion en vrais champs de la page (gestionnaire de mots de passe du navigateur)
        ConnexionNavigateur.formulaire = formulaireConnexionDeLaPage()
        monter(police) { AppWeb(conteneur, ::OutilEnLigne) }
    }
}

/** Langue du navigateur, ou français ; une clé absente de cette langue s'affiche en anglais, puis en français. */
private suspend fun chargerTextes() {
    val langue = langueDuNavigateur().substringBefore('-').lowercase()
            .takeIf { it in LocalizationManager.LANGUES_PROPOSEES } ?: "fr"
    telechargerTextes("fr")
    telechargerTextes(langue)
    LocalizationManager.preparerLangue = ::telechargerTextes
    LocalizationManager.initialize(langue)
}

/** Dépose les textes de [langue], et l'anglais qui complète les langues autres que le français. */
private suspend fun telechargerTextes(langue: String) {
    val langues = if (langue == "fr") setOf("fr") else setOf("en", langue)
    for (nom in langues.map { "strings_$it.json" }) {
        if (RessourcesWeb.lire(nom) != null) continue
        sansBloquer(nom) { lireTexte(nom) }?.let { RessourcesWeb.deposer(nom, it) }
    }
}

/** Page sans compte : le cookie de session d'un compte connecté dans ce navigateur ne part pas. */
private fun clientSansCompte() = HttpClient(Js) {
    configurerClientSync()
    engine { configureRequest { credentials = "omit".toJsString().unsafeCast() } }
}

/** Conteneur de l'application, qui retient ce que porte l'[ancre] de l'adresse (invitation, connexion, lien). */
private fun conteneurDeLaPage(ancre: String): ConteneurWeb {
    val conteneur = ConteneurWeb(
            http = HttpClient(Js) { configurerClientSync() },
            adresseServeur = origineDuSite(),
            chargerInstantane = { InstantaneNavigateur.charger() }
    )
    conteneur.nettoyagePage = ::retirerCadreImpression
    conteneur.inscriptionDemandee = ancre == "#inscription"
    // Retour d'une connexion par Google ou Apple : ticket à usage unique, retiré de l'adresse
    // (historique, rechargement de la page) dès qu'il est lu.
    if (ancre.startsWith("#externe=")) {
        conteneur.ticketConnexionExterne = ancre.removePrefix("#externe=").takeIf { it.isNotBlank() }
    }
    if (ancre.startsWith("#externe-erreur=")) {
        conteneur.erreurConnexionExterne = ancre.removePrefix("#externe-erreur=")
    }
    if (ancre.startsWith("#externe")) effacerAncreDeLaPage()
    // Lien d'un cas ou d'une boîte de dépôt : il vaut accès, il ne reste ni dans l'adresse ni
    // dans l'historique ; l'écran des cas le propose après la connexion.
    if (ancre.startsWith("#cas=") || ancre.startsWith("#depot=")) {
        LienRecuParLAdresse.retenir(origineDuSite().trimEnd('/') + "/" + ancre)
        effacerAncreDeLaPage()
    }
    // « Copier dans mon espace » de la page d'un TD : ouvert dans « Mes TD » après la connexion
    if (ancre.startsWith(ANCRE_MES_TD)) {
        CodeDeTdRecu.retenir(ancre.removePrefix(ANCRE_MES_TD))
        effacerAncreDeLaPage()
    }
    return conteneur
}

/** Dessine [contenu] dans l'élément `vetnutri` de la page, une fois la police de secours enregistrée. */
@OptIn(ExperimentalComposeUiApi::class)
private fun monter(police: ByteArray?, contenu: @Composable () -> Unit) {
    ComposeViewport(viewportContainerId = "vetnutri") {
        // La police de secours s'enregistre avant le premier texte (sinon il faudrait le redessiner).
        val polices = LocalFontFamilyResolver.current
        var policesPretes by remember { mutableStateOf(police == null) }
        LaunchedEffect(Unit) {
            if (police != null) {
                sansBloquer(POLICE_DE_SECOURS) { polices.preload(FontFamily(Font("RobotoComplet", police))) }
                policesPretes = true
            }
        }
        if (!policesPretes) return@ComposeViewport
        PolicesFigures.resolveur = polices
        contenu()
    }
    masquerAttente()
}
