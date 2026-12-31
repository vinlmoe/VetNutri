package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.Fusion
import fr.vetbrain.vetnutri_mp.Sync.Lignes
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Ce que la synchronisation a changé dans les fiches des patients depuis l'ouverture de
 * l'application : la ligne telle qu'elle était juste avant.
 *
 * Une fiche affichée peut être ouverte depuis longtemps quand elle est enregistrée. Le journal dit
 * si elle a changé entre-temps, et permet de retrouver l'état dont la saisie est partie : les deux
 * versions sont alors fusionnées au lieu que l'ancienne efface la nouvelle
 * ([RoomSyncLocalStore.enregistrerFiche]). En mémoire seulement, comme les fiches affichées.
 *
 * [jeton] est lu juste **avant** la lecture d'une fiche et gardé dans l'objet lu ; les lignes sont
 * publiées une fois la transaction validée, avant qu'une autre écriture puisse commencer.
 */
class JournalReceptions(private val limite: Int = LIMITE) {

    /**
     * Ligne reçue. [avant] : ce qu'elle était ; null : elle n'existait pas. [versionSupprimee] : version
     * de la suppression reçue, d'où partirait une restauration.
     */
    class Entree(
            val cle: CleLigne,
            val avant: String?,
            val auteur: String?,
            val date: Long?,
            val versionSupprimee: Long? = null
    )

    /** Les entrées sont numérotées de [plancher] + 1 à [plancher] + taille. */
    private class Etat(val plancher: Long, val entrees: List<Entree>)

    private val etat = MutableStateFlow(Etat(0, emptyList()))

    /** Dernière version écrite par une saisie qui a déjà été fusionnée : le départ de la suivante. */
    private val ecrites = MutableStateFlow<Map<Pair<CleLigne, Long>, Lignes>>(emptyMap())

    /** Repère du moment présent, à garder avec une fiche lue. */
    fun jeton(): Long = etat.value.let { it.plancher + it.entrees.size }

    /** Ajoute les lignes d'une transaction validée ; les plus anciennes partent au-delà de [limite]. */
    internal fun publier(nouvelles: List<Entree>) {
        if (nouvelles.isEmpty()) return
        etat.update { e ->
            val toutes = e.entrees + nouvelles
            val retirees = (toutes.size - limite).coerceAtLeast(0)
            Etat(e.plancher + retirees, if (retirees == 0) toutes else toutes.drop(retirees))
        }
    }

    /** Ce qui a été reçu depuis le [jeton]. */
    internal fun depuis(jeton: Long): Receptions {
        val e = etat.value
        if (jeton < e.plancher) return Receptions(e.entrees, complet = false)
        return Receptions(
                e.entrees.drop((jeton - e.plancher).coerceAtMost(e.entrees.size.toLong()).toInt()), complet = true
        )
    }

    internal fun derniereEcrite(fiche: CleLigne, jeton: Long): Lignes? = ecrites.value[fiche to jeton]

    internal fun noterEcrite(fiche: CleLigne, jeton: Long, lignes: Lignes) = ecrites.update { avant ->
        val suite = LinkedHashMap(avant)
        suite.remove(fiche to jeton)
        suite[fiche to jeton] = lignes
        if (suite.size > FICHES_GARDEES) suite.remove(suite.keys.first())
        suite
    }

    /** Lignes reçues depuis l'ouverture d'une fiche. [complet] faux : les plus anciennes sont oubliées. */
    internal class Receptions(private val entrees: List<Entree>, private val complet: Boolean) {

        /** La ligne à l'ouverture de la fiche ; null : pas reçue depuis, ou elle n'existait pas. */
        fun avant(cle: CleLigne): JsonObject? = entrees.firstOrNull { it.cle == cle }?.avant?.let(::lire)

        /** Version de la suppression reçue de la ligne ; null si elle n'a pas été supprimée du serveur. */
        fun versionSupprimee(cle: CleLigne): Long? = entrees.lastOrNull { it.cle == cle }?.versionSupprimee

        /** Auteur et date de la dernière modification reçue d'une des lignes de [cles]. */
        fun source(cles: Set<CleLigne>): Entree? =
                entrees.lastOrNull { it.cle in cles && it.auteur != null } ?: entrees.lastOrNull { it.cle in cles }

        /**
         * État de la fiche [racine] à son ouverture, à partir de ses lignes actuelles ; null si rien
         * n'y a été reçu depuis. Journal incomplet : état vide, chaque différence est alors à trancher.
         */
        fun base(racine: CleLigne, actuelles: Lignes, tables: Set<String>): Lignes? {
            if (!complet) return emptyMap()
            val premieres = LinkedHashMap<CleLigne, Entree>()
            for (e in entrees) if (e.cle.table in tables && e.cle !in premieres) premieres[e.cle] = e
            var touchee = false
            val base = LinkedHashMap(actuelles)
            for (k in actuelles.keys) {
                val e = premieres[k] ?: continue
                touchee = true
                if (e.avant == null) base.remove(k) else base[k] = lire(e.avant)
            }
            // Lignes supprimées depuis, la ligne parente avant ses lignes rattachées.
            val disparues = premieres.values.filter { it.cle !in actuelles }.sortedBy {
                TablesSynchronisees.requise(it.cle.table).rang
            }
            for (e in disparues) {
                val ligne = e.avant?.let(::lire) ?: continue
                if (e.cle == racine || Fusion.parent(e.cle.table, ligne) in base) {
                    base[e.cle] = ligne
                    touchee = true
                }
            }
            return base.takeIf { touchee }
        }

        private fun lire(texte: String): JsonObject = Json.parseToJsonElement(texte).jsonObject
    }

    private companion object {
        const val LIMITE = 20_000
        const val FICHES_GARDEES = 50
    }
}
