package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Où garder un texte : un fichier sur l'ordinateur, la mémoire de la page dans le navigateur. */
internal interface Carnet {
    /** Null : encore rien. */
    fun lire(): String?
    fun ecrire(texte: String)

    /** Change à chaque écriture. */
    fun date(): Long

    /** Nom à montrer si le contenu est illisible. */
    val nom: String
}

/** Rien n'est gardé après la fermeture de la page : la version web n'écrit pas sur le poste. */
internal class CarnetEnMemoire : Carnet {
    private var texte: String? = null
    private var ecritures = 0L
    override val nom = ""
    override fun lire(): String? = texte
    override fun date(): Long = ecritures
    override fun ecrire(texte: String) {
        this.texte = texte
        ecritures++
    }
}

/** Ce que l'on garde pour l'appeler dans un document. */
internal interface Enregistre {
    /** Son nom dans un document, donné une fois pour toutes. */
    val cle: String
    val nom: String
}

/**
 * Choix de l'utilisateur gardés à côté de la base, jamais dedans. [quoi] : « comparaison » ou « analyse », pour les
 * messages et la clé par défaut.
 */
internal class Registre<T : Enregistre>(private val carnet: Carnet, element: KSerializer<T>, private val quoi: String) {
    private val liste = ListSerializer(element)

    fun lire(): List<T> {
        val texte = carnet.lire() ?: return emptyList()
        return try {
            JSON.decodeFromString(liste, texte)
        } catch (e: IllegalArgumentException) {
            AppLog.w("Modules", "Fichier illisible : ${e.message}")
            throw ErreurModule(translate("documents.erreur.${quoi}sIllisibles", carnet.nom))
        }
    }

    fun trouver(cle: String): T {
        val toutes = lire()
        return toutes.firstOrNull { it.cle.equals(cle, ignoreCase = true) }
            ?: toutes.firstOrNull { Recherche.normaliser(it.nom) == Recherche.normaliser(cle) }
            ?: throw ErreurModule(
                translate("documents.erreur.${quoi}Inconnue", cle) + suggestion(cle, toutes.map { it.cle })
            )
    }

    /** Remplace celui de même clé, ou l'ajoute. */
    fun enregistrer(x: T) {
        val toutes = lire()
        ecrire(if (toutes.any { it.cle == x.cle }) toutes.map { if (it.cle == x.cle) x else it } else toutes + x)
    }

    fun oublier(cle: String) = ecrire(lire().filter { it.cle != cle })

    fun nouvelleCle(nom: String): String = cleLibre(nom, quoi, lire().map { it.cle })

    /** Clé libre pour [nom], et le nom à garder : suivi du même numéro que la clé si une autre la portait déjà. */
    fun nommer(nom: String): Pair<String, String> {
        val cle = nouvelleCle(nom)
        val numero = cle.removePrefix(cleLibre(nom, quoi, emptyList())).removePrefix("-")
        return cle to if (numero.isEmpty()) nom else "$nom $numero"
    }

    /** Une figure écrite avant n'est plus à jour. */
    fun date(): Long = carnet.date()

    private fun ecrire(x: List<T>) = carnet.ecrire(JSON.encodeToString(liste, x))

    private companion object {
        val JSON = Json { prettyPrint = true; ignoreUnknownKeys = true }
    }
}

internal typealias Comparaisons = Registre<Comparaison>

internal typealias Analyses = Registre<AnalyseAliments>

/** Comparaisons de rations et analyses d'aliments que les documents appellent par leur nom. */
internal class Enregistres(carnetComparaisons: Carnet, carnetAnalyses: Carnet) {
    val comparaisons = Comparaisons(carnetComparaisons, Comparaison.serializer(), "comparaison")
    val analyses = Analyses(carnetAnalyses, AnalyseAliments.serializer(), "analyse")

    fun dates(): String = "${comparaisons.date()} ${analyses.date()}"
}

private val HORS_NOM = Regex("[^a-z0-9]+")

/** Nom sans accent ni espace, pour un fichier ou une clé : « Croquettes / ménagère » donne « croquettes-menagere ». */
internal fun nomEnTirets(nom: String): String = Recherche.normaliser(nom).replace(HORS_NOM, "-").trim('-')

/** Clé libre tirée du nom. */
internal fun cleLibre(nom: String, defaut: String, prises: List<String>): String {
    val base = nomEnTirets(nom).take(40).trim('-').ifEmpty { defaut }
    return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { it !in prises }
}
