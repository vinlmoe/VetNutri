package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Fiche [id] de [table] telle que le serveur l'attend (`content`) : `{table, rowId, rows}`. */
internal fun contenuDeFiche(table: String, id: String, lignes: LignesFiche): JsonObject = buildJsonObject {
    put("table", table)
    put("rowId", id)
    put("rows", JsonObject(lignes.mapValues { (_, l) -> JsonArray(l) }))
}

/**
 * Corps de `POST /catalog/proposals` : révision d'une fiche partagée ([revision] : la fiche
 * corrigée), sinon fiche personnelle de l'[espace] à partager.
 */
internal fun corpsDeProposition(
        table: String, id: String, revision: LignesFiche?, espace: String, justification: String, source: String?
): JsonObject = buildJsonObject {
    put("kind", if (revision != null) "revision" else "creation")
    if (revision == null) put("workspaceId", espace)
    put("targetTable", table)
    put("targetId", id)
    if (revision != null) put("content", contenuDeFiche(table, id, revision))
    put("justification", justification.trim())
    source.ouNullSiVide()?.let { put("source", it) }
}

/**
 * Version vivante la plus récente de chaque fiche remplacée de [ids]. [successeur] : identifiant de
 * la fiche qui remplace une fiche dépréciée, null sinon ; [presente] : la fiche peut être lue ici.
 */
internal suspend fun suivreRemplacements(
        ids: Collection<String>, successeur: suspend (String) -> String?, presente: suspend (String) -> Boolean
): Map<String, String> {
    val resultat = LinkedHashMap<String, String>()
    for (id in ids.toSet()) {
        val vus = mutableSetOf(id)
        var courant = successeur(id)
        while (courant != null && vus.add(courant)) {
            if (presente(courant)) resultat[id] = courant
            courant = successeur(courant)
        }
    }
    return resultat
}

/** Identifiant de la fiche qui remplace une fiche dépréciée ; null : fiche en vigueur ou sans remplaçante. */
internal fun remplacante(depreciee: Boolean?, remplacePar: String?): String? =
        remplacePar?.takeIf { depreciee == true && it.isNotBlank() }
