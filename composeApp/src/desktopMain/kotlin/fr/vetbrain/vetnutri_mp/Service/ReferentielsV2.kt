package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import java.io.File

// Noms des tables selon la version de VetNutri 2
internal val TABLES_BIBLIO = listOf("BIBLIO_REFS", "BIBLIO_REF", "Biblio")
internal val TABLES_EQUATIONS = listOf("EQUATIONS", "equation")
internal val TABLES_REFERENTIELS = listOf("REFERENCE_EV", "dataRef")
internal val TABLES_COEFFICIENTS = listOf("REFERENCE_EV_COEFFICIENTS", "coef")

/** Noms du fichier des référentiels selon la version et le système. */
private val FICHIERS_REFERENTIELS = listOf(
    "ref.db", "Ref.db", "REF.db", "Data-Ref.db", "data-ref.db", "references.db", "refs.db"
)

/** Référentiels livrés avec les deux versions : UUID de VetNutri 2 → UUID de l'application. */
private val UUID_TRADUITS = mapOf(
    "a1e31f4d-ea50-4865-b371-c6c06ebcc02b" to "a4c16357-5ca0-40e0-b6a7-10fb2891c77a", // Adulte
    "a96c263d-9571-4748-b7b7-a9d3b85620fa" to "54ffe7ad-ca54-4af9-ab9a-c159f018d2ec", // Adulte 9-25kg
    "1f7cdc6e-d4e3-4169-a3a8-d0a4bedc9908" to "28d0462e-1662-4374-bcbe-d1e31be1ba6c" // Adulte <9kg
)

/** Référentiels livrés dont l'UUID n'a pas changé. */
private val UUID_INCHANGES = setOf(
    "a4c16357-5ca0-40e0-b6a7-10fb2891c77a", // Adulte
    "105a39b1-c797-4b72-a4db-79035df1c19d", // Adulte >25kg
    "936a07a3-239a-4414-967e-eeb8906984bf", // Arthrosis
    "202af15d-c0fa-4ed9-81d5-1ca5e9e94a8a", // Avant sevrage
    "84f4633d-cfeb-4c03-96a6-1d6d7c0eccd2", // CKD
    "e494287e-5532-4f89-85ad-aaa8248053b4", // CKD
    "03f44571-9b09-4406-bdd4-21cb3ba235ea", // Cardio (>C1)
    "77e8d58b-e78a-4f1e-902f-1b60e96f4141", // Cardio (>C1)
    "5ac72656-f825-47b9-a719-a845bd88ad19", // Croissance
    "b2f03b6e-014f-49f2-9e08-a644cb1bec17", // Croissance
    "16fefe59-a87e-4bf8-9c12-1535c1532bad", // Croissance grandes races <7 mois
    "9560d6ce-89de-471a-91bf-93932a594b2f", // DCM
    "c252af95-fb7f-4cd7-b5af-a6b098f118c4", // DCM
    "1d17d4fc-16ba-4f61-9e9c-13004b93e57e", // Gestation
    "8cac807d-d110-404e-91b3-150d68826180", // Gestation
    "d05ad591-a2d7-4253-8f42-cd03e3f18334", // Hospitalisation
    "e9ce41d1-f3d9-4981-9934-3abdc7109825", // Hospitalisation
    "839e3bb9-2b4f-445c-aed7-4879e4a9c8a5", // Hypercalcemia
    "da67dbba-2583-4c34-b6d2-a92755af37f4", // Lactation
    "f9d12195-41f7-4170-864b-92e32569496e", // Lactation
    "2744b605-11ab-41aa-a488-913fe819008a", // Pancreatitis
    "9edcb377-3648-41e3-befc-1188fabe2994" // Primate
)

internal val NOMBRE_UUID_CONNUS = UUID_TRADUITS.size + UUID_INCHANGES.size

/** UUID sans accolades ni majuscules, que VetNutri 2 écrit selon les tables. */
internal fun String.uuidNormalise(): String = trim().trim('{', '}').lowercase()

/** UUID dans l'application du référentiel V2 ; celui d'un référentiel inconnu ne change pas. */
internal fun String.uuidDansApplication(): String {
    val normalise = uuidNormalise()
    return UUID_TRADUITS[normalise] ?: if (normalise in UUID_INCHANGES) normalise else this
}

/** Un numéro de référence bibliographique n'est pas un UUID : il ne désigne rien dans l'application. */
internal fun String.siUuid(): String? = takeIf { length >= 32 && '-' in it }

/** Référentiel de l'ancienne base. */
internal class ReferentielV2(val uuid: String, private val nom: String, val maladie: Boolean) {
    /** « uuid (nom) » */
    val designation: String get() = if (nom.isBlank()) uuid else "$uuid ($nom)"
}

/** Les premiers de ces référentiels, pour le journal. */
internal fun Collection<ReferentielV2>.exemples(): String =
    take(8).joinToString { it.designation + if (it.maladie) " [maladie]" else "" }

/** Référentiels de l'ancienne base, lus avant l'import pour y rattacher les consultations. */
internal class ReferentielsV2(private val parUuid: Map<String, ReferentielV2>) {
    private val parUuidNormalise = parUuid.values.associateBy { it.uuid.uuidNormalise() }

    val nombre: Int get() = parUuid.size

    fun exemples(): String = parUuid.values.exemples()

    /** Null pour un référentiel inconnu. */
    fun estMaladie(uuid: String): Boolean? = parUuid[uuid]?.maladie

    /** Colonnes de [ligne] dont la valeur est l'UUID d'un référentiel. */
    fun cites(ligne: LigneV2): List<Pair<String, ReferentielV2>> = ligne.colonnes.mapNotNull { (colonne, valeur) ->
        if (colonne.equals("UUID", ignoreCase = true)) return@mapNotNull null
        valeur.renseigne()?.let { parUuidNormalise[it.uuidNormalise()] }?.let { colonne to it }
    }
}

/** Fichier de [dossier] qui contient les référentiels : d'abord les noms connus, puis tous les fichiers .db. */
internal fun fichierDesReferentiels(dossier: File): File? =
    FICHIERS_REFERENTIELS.map { File(dossier, it) }.firstOrNull { it.exists() && contientReferentiels(it) }
        ?: dossier.listFiles { f -> f.isFile && f.name.endsWith(".db", ignoreCase = true) }
            ?.firstOrNull(::contientReferentiels)

private fun contientReferentiels(fichier: File): Boolean =
    lireOuNull(JOURNAL_V2, "Base illisible (${fichier.name})") {
        BaseV2(fichier).use { v2 ->
            listOf(TABLES_BIBLIO, TABLES_EQUATIONS, TABLES_REFERENTIELS).any { v2.trouver(it) != null }
        }
    } ?: false

/** Référentiels de [fichier] ; aucun s'il est absent ou illisible. */
internal fun lireReferentiels(fichier: File?): ReferentielsV2 {
    val parUuid = fichier?.let {
        lireOuNull(JOURNAL_V2, "Référentiels illisibles (${it.name})") { BaseV2(it).use(BaseV2::referentielsParUuid) }
    }
    return ReferentielsV2(parUuid.orEmpty())
}

private fun BaseV2.referentielsParUuid(): Map<String, ReferentielV2> {
    val parUuid = LinkedHashMap<String, ReferentielV2>()
    val table = trouver(TABLES_REFERENTIELS) ?: return parUuid
    lignes("SELECT * FROM $table").forEach { l ->
        val uuid = l.texteParmi("UUID") ?: return@forEach
        parUuid[uuid] = ReferentielV2(
            uuid, l.texteParmi("nom", "name").orEmpty(), l.entierParmi("disease", "maladie") == 1
        )
    }
    // Des consultations citent une méthode (method) plutôt que son référentiel : targetMethod relie les deux
    if (contient("targetMethod") && contient("method")) lignesOuVide("SELECT * FROM targetMethod").forEach { l ->
        val methode = l.texteParmi("methodRef", "refMethod", "methodId", "idMethod", "method", "UUID_method")
        val referentiel = l.texteParmi("refRef", "dataRefRef", "dataRefId", "idRef", "reference", "UUID_ref")
            ?.let(parUuid::get)
        if (methode != null && referentiel != null) parUuid[methode.uuidNormalise()] = referentiel
    }
    return parUuid
}
