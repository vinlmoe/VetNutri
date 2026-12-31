package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.PreferencesEspece
import fr.vetbrain.vetnutri_mp.Data.jsonStocke
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

private const val TAG = "PreferencesRepository"
private const val CLE_PREFERENCES = "app_preferences"
private const val CLE_ILLISIBLES = "app_preferences_illisibles"

/** Catégories de nutriments enregistrées ; une catégorie absente du stockage est lue vide. */
private val CATEGORIES = listOf("BASE", "MACRO", "MIN", "VITAM", "LIPID", "AMA", "ANA", "OTHER")

/** « \ » écrit tel quel : jusqu'à la version 3.4.4, seuls les guillemets étaient échappés. */
private val BARRE_NON_ECHAPPEE = Regex("""\\(?!")""")

/** Où sont gardées les préférences : sur le poste (applications installées) ou avec le compte (version web). */
interface StockagePreferences {
    /** Texte enregistré, null s'il n'y en a pas. */
    suspend fun lire(): String?

    suspend fun ecrire(texte: String)

    /** Garde à part un [texte] illisible, que la prochaine écriture remplacerait. */
    suspend fun mettreDeCote(texte: String)
}

private class PreferencesDuPoste(private val poste: PreferencesStorage) : StockagePreferences {
    override suspend fun lire(): String? = poste.getString(CLE_PREFERENCES).ouNullSiVide()

    override suspend fun ecrire(texte: String) = poste.saveString(CLE_PREFERENCES, texte)

    /** Sous la première clé libre : un second texte illisible ne remplace pas le premier. */
    override suspend fun mettreDeCote(texte: String) {
        val cles = generateSequence(1) { it + 1 }.map { if (it == 1) CLE_ILLISIBLES else "${CLE_ILLISIBLES}_$it" }
        for (cle in cles) {
            val garde = poste.getString(cle)
            if (garde.isEmpty()) poste.saveString(cle, texte)
            if (garde.isEmpty() || garde == texte) return
        }
    }
}

/** Préférences de l'application : coordonnées de l'utilisateur et choix par espèce, partagés par toutes les vues. */
class PreferencesRepository(private val stockage: StockagePreferences) {
    constructor(poste: PreferencesStorage) : this(PreferencesDuPoste(poste))

    /** Lectures et enregistrements l'un après l'autre : une lecture lente ne remplace pas un choix plus récent. */
    private val verrou = Mutex()

    /** La dernière lecture a échoué : ce que contient le stockage est inconnu, rien ne doit l'écraser. */
    private var nonLues = false

    /** Avance à chaque [oublier] : une lecture commencée avant ne montre plus rien. */
    private var session = 0

    private val _preferencesFlow = MutableStateFlow<PreferencesApplication?>(null)

    /** Préférences courantes ; null tant qu'elles n'ont pas été lues sur le stockage. */
    val preferencesFlow: StateFlow<PreferencesApplication?> = _preferencesFlow.asStateFlow()

    /** Préférences courantes, ou celles par défaut tant que rien n'a été lu. */
    val preferences: PreferencesApplication
        get() = _preferencesFlow.value ?: PreferencesApplication.createDefault()

    /**
     * Préférences courantes, lues sur le stockage au premier appel (et tant qu'il ne répond pas). À défaut, celles par
     * défaut, et l'utilisateur est prévenu.
     */
    suspend fun getLoadedPreferences(): PreferencesApplication {
        verrou.withLock { if (_preferencesFlow.value == null || nonLues) charger() }
        return preferences
    }

    private suspend fun charger(): Unit = withContext(AppDispatchers.IO) {
        val ouverte = session
        try {
            val lues = stockage.lire()?.let { lireOuMettreDeCote(it) } ?: PreferencesApplication.createDefault()
            if (ouverte != session) return@withContext
            _preferencesFlow.value = lues
            nonLues = false
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            if (ouverte != session) return@withContext
            if (!nonLues) signalerEchec("preferences.nonLues", e)
            nonLues = true
            _preferencesFlow.value = PreferencesApplication.createDefault()
        }
    }

    /** Null si le [texte] est illisible : il est gardé de côté, et l'utilisateur prévenu. */
    private suspend fun lireOuMettreDeCote(texte: String): PreferencesApplication? {
        lireOuNull(TAG, "Préférences illisibles") { lirePreferences(texte) }?.let { return it }
        stockage.mettreDeCote(texte)
        UserErrors.report(translate("preferences.illisibles"))
        return null
    }

    /**
     * Oublie les préférences sans les retirer du stockage (version web : fin de session ou changement de compte) ; le
     * praticien suivant ne voit pas le nom, le numéro d'ordre ni les coordonnées du précédent.
     */
    fun oublier() {
        session++
        nonLues = false
        _preferencesFlow.value = null
    }

    /** Enregistre les préférences ; lève une erreur, sans rien changer, si elles n'ont pas pu l'être. */
    suspend fun savePreferences(preferences: PreferencesApplication): Unit = withContext(AppDispatchers.IO) {
        verrou.withLock {
            check(!nonLues) { translate("preferences.rouvrir") }
            val ouverte = session
            stockage.ecrire(jsonStocke.encodeToString(preferences.aStocker()))
            if (ouverte == session) _preferencesFlow.value = preferences
        }
    }
}

/** Format enregistré des préférences : noms et ordre des champs sont lus par toutes les versions de l'application. */
@Serializable
private data class PreferencesStockees(
    val version: Int = 0,
    val user: UtilisateurStocke = UtilisateurStocke(),
    val species: Map<String, EspeceStockee> = emptyMap()
)

/** Coordonnées de l'utilisateur dans [PreferencesStockees]. */
@Serializable
private data class UtilisateurStocke(
    val name: String = "",
    val orderNumber: String = "",
    val address: String = "",
    val postalCode: String = "",
    val city: String = "",
    val phone: String = "",
    val email: String = ""
)

/** Choix pour une espèce dans [PreferencesStockees] ; [equations] : identifiants des équations complémentaires. */
@Serializable
private data class EspeceStockee(
    val expressionId: Int = TypeExpressionBesoin.DEFAULT.id,
    val nutrients: Map<String, List<Int>> = emptyMap(),
    val equations: List<String> = emptyList()
)

private fun PreferencesApplication.aStocker() = PreferencesStockees(
    version = versionPreferences,
    user = UtilisateurStocke(nomUtilisateur, numeroOrdre, adressePostale, codePostal, ville, telephone, email),
    species = preferencesParEspece.mapValues { (_, espece) ->
        EspeceStockee(
            espece.typeExpressionBesoinId, espece.nutrimentsSelectionnes, espece.equationsComplementaires.keys.toList()
        )
    }
)

private fun lirePreferences(texte: String): PreferencesApplication {
    val lues = try {
        jsonStocke.decodeFromString<PreferencesStockees>(texte)
    } catch (_: SerializationException) {
        jsonStocke.decodeFromString<PreferencesStockees>(texte.replace(BARRE_NON_ECHAPPEE) { "\\\\" })
    }
    val connues = Espece.valuesExcept().map { it.name }.filter { it in lues.species }
    return PreferencesApplication(
        preferencesParEspece = connues.associateWith { nom ->
            val espece = lues.species.getValue(nom)
            PreferencesEspece(
                espece = nom,
                typeExpressionBesoinId = espece.expressionId,
                nutrimentsSelectionnes = CATEGORIES.associateWith { espece.nutrients[it].orEmpty() },
                equationsComplementaires = espece.equations.filter { it.isNotBlank() }.associateWith { it }
            )
        },
        nomUtilisateur = lues.user.name,
        numeroOrdre = lues.user.orderNumber,
        adressePostale = lues.user.address,
        codePostal = lues.user.postalCode,
        ville = lues.user.city,
        telephone = lues.user.phone,
        email = lues.user.email
    )
}
