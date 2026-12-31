package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.serialization.json.JsonObject

/**
 * Exécute [bloc] dans un point de reprise : un échec annule ses écritures, est noté au journal
 * ([echec] : ce qui n'a pas été fait) et n'arrête pas le reste. Vrai si tout est écrit.
 */
internal suspend fun EcritureLocale.tenter(echec: String, bloc: suspend EcritureLocale.() -> Unit): Boolean = try {
    essayer(bloc)
    true
} catch (e: Exception) {
    e.rethrowIfCancellation()
    AppLog.w("Synchronisation", "$echec : ${e.message}")
    false
}

/**
 * Écrit la ligne racine d'une fiche en lecture seule ([portee] : base partagée ou groupe) ; ses
 * anciennes lignes enfants sont retirées, celles du serveur suivent.
 */
internal suspend fun EcritureLocale.ecrireFicheEnLectureSeule(
        table: String, id: String, ligne: JsonObject, portee: String, rowVersion: Long?, server: InfosServeur?
) {
    for (enfant in TablesSynchronisees.enfants(table)) enfant.parent?.let { supprimerOu(enfant.nom, it.colonne, id) }
    DoublonsSync.resoudre(this, table, ligne)
    val cle = ecrire(table, ligne)
    ecrireMeta(MetaLigne(table, cle, portee, rowVersion, server?.version, server?.deprecated, server?.remplacePar))
}

/**
 * Fiches de [portee] que le serveur ne donne plus ([vues] : table → identifiants reçus) : retirées
 * de l'appareil, sauf si une ligne locale les cite (marquées dépréciées). Retourne le nombre retiré.
 */
internal suspend fun SyncLocalStore.retirerDisparues(portee: String, vues: Map<String, Set<String>>): Int {
    var retirees = 0
    for (table in TablesSynchronisees.famillesCatalogue.keys) for (meta in metas(portee, table)) {
        val id = CleSync.valeurs(meta.cle).first().toString()
        if (id in vues[table].orEmpty()) continue
        val citee = estCitee(table, id)
        appliquer {
            if (citee) {
                ecrireMeta(meta.copy(deprecated = true))
            } else {
                if (tenter("Fiche disparue gardée ($portee, $table)") { supprimer(table, meta.cle) }) retirees++
                supprimerMeta(table, meta.cle)
            }
        }
    }
    return retirees
}

/**
 * Contraintes d'unicité locales (index uniques autres que la clé, les mêmes qu'au serveur) : avant
 * d'écrire une ligne reçue, une ligne locale d'une autre clé qui a la même valeur unique est retirée,
 * sinon l'écriture échouerait et les deux appareils divergeraient. Si elle avait une modification en
 * attente, elle est gardée dans SYNC_CONFLICTS (type [TypeConflit.DOUBLON]) ; si le serveur la
 * connaissait, sa suppression part au prochain envoi.
 */
internal object DoublonsSync {
    suspend fun resoudre(e: EcritureLocale, table: String, ligne: JsonObject) {
        for (autre in e.doublons(table, ligne)) {
            val attente = e.attente(table, autre)
            val meta = e.meta(table, autre)
            if (attente != null) {
                e.noterConflit(table, autre, TypeConflit.DOUBLON, "server", e.lire(table, autre), attente.suppression,
                        translate("sync.motif.doublon"))
            }
            e.supprimer(table, autre)
            e.retirerAttente(table, autre)
            if (attente != null && meta?.portee == TablesSynchronisees.PORTEE_ESPACE && meta.rowVersion != null) {
                e.marquerAttente(table, autre, OperationSync.DELETE, maintenantMs())
            } else if (meta?.portee == TablesSynchronisees.PORTEE_ESPACE) {
                e.supprimerMeta(table, autre)
            }
        }
    }
}
