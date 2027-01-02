package fr.vetbrain.vetnutri_mp.Localization

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Contenu d'un fichier `strings_*.json` : clé → texte. */
@Serializable
data class LocalizedStrings(val translations: Map<String, String> = mapOf())

/** Langue de l'interface et ses textes. Lus dans une composition, ils suivent un changement de langue. */
object LocalizationManager {
    private const val TAG = "LocalizationManager"
    private const val KEY_LOCALE = "selected_locale"

    /** Langues traduites : une autre langue du système donne le français. */
    val LANGUES_PROPOSEES = setOf("fr", "en", "zh")

    private val scope = CoroutineScope(AppDispatchers.Main + SupervisorJob())
    private val resourceReader = ResourceReader()

    /** Langues déjà lues. */
    private val textesLus = mutableMapOf<String, LocalizedStrings>()
    private var strings by mutableStateOf<LocalizedStrings?>(null)

    var currentLocale by mutableStateOf("fr")
        private set

    /** Rend lisibles les textes d'une langue avant son affichage : la version web les télécharge. */
    var preparerLangue: suspend (String) -> Unit = {}

    /** Dernière langue demandée : une préparation plus lente ne remplace pas un choix plus récent. */
    private var langueDemandee: String? = null

    /**
     * Charge la langue choisie par l'utilisateur ; sans choix enregistré, garde celle du démarrage
     * (langue du navigateur ou du système).
     */
    suspend fun loadLocale() {
        val langue = lireOuNull(TAG, "Langue enregistrée illisible") {
            createPreferencesStorage()
                .getString(KEY_LOCALE, currentLocale.takeIf { it in LANGUES_PROPOSEES } ?: "fr")
        }
        initialize(langue ?: "fr")
    }

    /** Affiche [locale] sans l'enregistrer comme choix de l'utilisateur. */
    fun initialize(locale: String = "fr") {
        if (strings != null && currentLocale == locale) return
        currentLocale = locale
        loadStrings()
    }

    /** Langue choisie par l'utilisateur : affichée, puis gardée pour les prochaines ouvertures. */
    fun setLocale(locale: String) {
        scope.launch { choisir(locale) }
    }

    /** Sans les textes de [locale] (connexion coupée), la langue affichée reste. */
    internal suspend fun choisir(locale: String) {
        langueDemandee = locale
        if (currentLocale == locale) return
        lireOuNull(TAG, "Langue non préparée ($locale)") { preparerLangue(locale) }
        if (langueDemandee != locale || textes(locale) == null) return
        currentLocale = locale
        loadStrings()
        lireOuNull(TAG, "Langue non enregistrée") {
            createPreferencesStorage().saveString(KEY_LOCALE, locale)
        }
    }

    /** Une langue sans fichier donne le français. */
    private fun loadStrings() {
        val lus = textes(currentLocale)
        if (lus != null) {
            strings = lus
        } else if (currentLocale != "fr") {
            currentLocale = "fr"
            loadStrings()
        }
    }

    /** Texte de [key] dans la langue choisie, à défaut en anglais, puis en français ; inconnue partout, [key]. */
    fun translate(key: String): String {
        strings?.translations?.get(key)?.let { return it }
        if (currentLocale != "fr") textes("en")?.translations?.get(key)?.let { return it }
        return textes("fr")?.translations?.get(key) ?: key
    }

    private fun textes(langue: String): LocalizedStrings? =
        textesLus[langue] ?: lireOuNull(TAG, "Textes illisibles ($langue)") {
            jsonEchange.decodeFromString<LocalizedStrings>(resourceReader.readResource("strings_$langue.json"))
                .also { textesLus[langue] = it }
        }
}
