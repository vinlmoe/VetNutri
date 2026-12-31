package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationDao
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationEntity
import fr.vetbrain.vetnutri_mp.DataBase.EquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvCoefficientEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvNutrientEntity
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Repository.parLots
import fr.vetbrain.vetnutri_mp.Utils.LegacyV2Mappings
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull

/** Références bibliographiques, équations et référentiels de [v2]. */
internal class ImportReferentielsV2(private val v2: BaseV2, private val reprise: RepriseV2) {
    private val biblioRefDao = reprise.base.biblioRefDao()
    private val equationDao = reprise.base.equationDao()
    private val referenceEvDao = reprise.base.referenceEvDao()

    /** Référentiels créés par cette reprise, les seuls à compléter : ceux de l'application ne changent pas. */
    private val nouveaux = mutableSetOf<String>()

    /** Reprend ce que l'application n'a pas ; rend le référentiel de chaque coefficient V2, par UUID normalisé. */
    suspend fun importer(fichier: String): Map<String, String> {
        reprise.journal("Tables $fichier: ${v2.tables.joinToString()}")
        table(TABLES_BIBLIO, "table bibliographique reconnue")?.let { importerBiblios(it) }
        table(TABLES_EQUATIONS, "table d'équations reconnue")?.let { importerEquations(it) }
        table(TABLES_REFERENTIELS, "table de références nutritionnelles reconnue")?.let { importerReferentiels(it) }
        importerEquationsNutriments()
        val coefficients = v2.trouver(TABLES_COEFFICIENTS)?.let { importerCoefficients(it) }.orEmpty()
        journaliserFormats()
        importerBesoins()
        return coefficients
    }

    /** Table portant un des noms [candidats], annoncée dans le journal avec ses colonnes. */
    private suspend fun table(candidats: List<String>, intitule: String): String? {
        val table = v2.trouver(candidats)
        reprise.journal(
            if (table != null) "Colonnes $table: ${v2.colonnes(table).joinToString()}"
            else "Aucune $intitule parmi: ${candidats.joinToString()}"
        )
        return table
    }

    private suspend fun importerBiblios(table: String) {
        val lignes = v2.lignes("SELECT * FROM $table")
        reprise.journal("${lignes.size} références bibliographiques trouvées")
        val compte = reprise.biblios
        lignes.forEach { l ->
            reprise.essayer({ "BiblioRef ${l.texteParmi("UUID")}" }) {
                val uuid = l.texteParmi("UUID") ?: return@essayer
                if (biblioRefDao.getBiblioRefById(uuid) != null) {
                    compte.ecartes++
                    return@essayer
                }
                biblioRefDao.insertBiblioRef(
                    BiblioRefEntity(
                        uuid = uuid,
                        firstAuthor = l.texteParmi("fAuthor", "firstAuthor", "first_author", "author").orEmpty(),
                        year = l.entierParmi("year") ?: 0,
                        completeRef = l.texteParmi("fullRef", "completeRef", "complete_ref", "reference").orEmpty(),
                        comments = l.texteParmi("comments", "comment").orEmpty(),
                        bibtex = "",
                        consistent = l.entierParmi("consistent") ?: 1
                    )
                )
                compte.repris++
            }
        }
        reprise.journal("BiblioRefs importées: ${compte.repris}, ignorées: ${compte.ecartes}")
    }

    private suspend fun importerEquations(table: String) {
        val lignes = v2.lignes("SELECT * FROM $table")
        reprise.journal("${lignes.size} équations trouvées")
        val compte = reprise.equations
        lignes.forEach { l ->
            reprise.essayer({ "Equation ${l.texteParmi("UUID")}" }) {
                val uuid = l.texteParmi("UUID") ?: return@essayer
                if (equationDao.getEquationById(uuid) != null) {
                    compte.ecartes++
                    return@essayer
                }
                equationDao.insertEquation(
                    EquationEntity(
                        uuid = uuid,
                        name = l.texteParmi("name") ?: "Équation importée",
                        description = l.texteParmi("description").orEmpty(),
                        equationScript = l.texteParmi("script", "equationScript")
                            ?.let(LegacyV2Mappings::transpileScript) ?: "0",
                        specie = l.texteParmi("speciesRef", "Specie", "species")?.let(::espece),
                        kind = LegacyV2Mappings.equationKindNames[l.entierParmi("kind") ?: 0] ?: "ENERGYNEED",
                        consistent = l.entierParmi("consistent") != 0,
                        bibRef = l.texteParmi("refBiblio", "bibRef", "bib_ref", "biblio")?.siUuid(),
                        variables = "[]",
                        nutrient = l.entierParmi("nutrient")?.takeIf { it != 0 }?.toString(),
                        ratio = false
                    )
                )
                compte.repris++
            }
        }
        reprise.journal("Équations importées: ${compte.repris}, ignorées: ${compte.ecartes}")
    }

    /** Nom de l'énumération [Espece] d'une espèce V2, écrite en numéro ou en nom ; null pour « toutes ». */
    private fun espece(code: String): String? = when (val numero = code.toIntOrNull()) {
        null -> LegacyV2Mappings.speciesEnumName(code)
        else -> LegacyV2Mappings.speciesEnumNames[numero]
    }

    private suspend fun importerReferentiels(table: String) {
        val lignes = v2.lignes("SELECT * FROM $table")
        reprise.journal("${lignes.size} références nutritionnelles trouvées")
        val compte = reprise.referentiels
        lignes.forEach { l ->
            reprise.essayer({ "ReferenceEv ${l.texteParmi("UUID")}" }) {
                // UUID traduit avant de chercher : un référentiel livré avec les deux versions serait sinon en double
                val uuid = l.texteParmi("UUID")?.uuidDansApplication() ?: return@essayer
                if (referenceEvDao.getReferenceEvById(uuid) != null) {
                    compte.ecartes++
                    return@essayer
                }
                referenceEvDao.insertReferenceEv(referentiel(uuid, l))
                compte.repris++
                nouveaux += uuid
                mapOf("BW" to "BWeqRef", "BEE" to "SERRef", "DEcom" to "DEcomRef", "DEraw" to "DErawRef")
                    .forEach { (role, colonne) ->
                        val equation = l.texteParmi(colonne)
                        if (!equation.isNullOrBlank()) relier(uuid, equation, role)
                    }
            }
        }
        reprise.journal("Références nutritionnelles importées: ${compte.repris}, ignorées: ${compte.ecartes}")
    }

    private fun referentiel(uuid: String, l: LigneV2) = ReferenceEvEntity(
        uuid = uuid,
        nom = l.texteParmi("name", "nom").orEmpty(),
        description = l.texteParmi("description").orEmpty(),
        maladie = l.entierParmi("disease", "maladie") == 1,
        nomMaladie = "",
        nomEnergie = l.texteParmi("SERname", "nomEnergie", "nameEnergy").orEmpty(),
        consistent = l.entierParmi("consistent") ?: 1,
        // Un référentiel exige une espèce : « toutes » s'y écrit CH, et non null comme dans une équation
        espece = l.texteParmi("specie", "species", "espece")?.takeIf { it.isNotBlank() }?.let(::espece)
            ?: Espece.CH.name,
        stadePhysio = l.entierParmi("stadePhysio", "physio", "stade", "physioStade")
            ?.let(LegacyV2Mappings.stageLabels::get) ?: StadePhysio.ADULTE.name,
        nomk1 = l.texteParmi("k1Name", "nomk1").orEmpty(),
        nomk2 = l.texteParmi("k2Name", "nomk2").orEmpty(),
        nomk3 = l.texteParmi("k3Name", "nomk3").orEmpty(),
        nomk4 = l.texteParmi("k4Name", "nomk4").orEmpty(),
        nomk5 = l.texteParmi("k5Name", "nomk5").orEmpty()
    )

    /** Relie une équation à un référentiel ; faux si elle n'a pas été reprise. */
    private suspend fun relier(referentiel: String, equation: String, role: String): Boolean =
        lireOuNull(JOURNAL_V2, "Équation $equation non reliée à $referentiel") {
            referenceEvDao.insertEquationRelation(ReferenceEvEquationEntity(referentiel, equation, role))
        } != null

    /** Équations de besoin des référentiels. */
    private suspend fun importerEquationsNutriments() {
        if (!v2.contient("speReqEq")) return
        var liens = 0
        v2.lignes("SELECT * FROM speReqEq").forEach { l ->
            val referentiel = l.texteParmi("refRef")?.uuidDansApplication() ?: return@forEach
            val equation = l.texteParmi("refEq") ?: return@forEach
            if (referentiel in nouveaux && relier(referentiel, equation, "NUT")) liens++
        }
        if (liens > 0) reprise.journal("Liens speReqEq importés: $liens")
    }

    /** Rend le référentiel de tous les coefficients, même déjà repris : des consultations ne citent que ceux-ci. */
    private suspend fun importerCoefficients(table: String): Map<String, String> {
        reprise.journal("Colonnes $table: ${v2.colonnes(table).joinToString()}")
        val referentiels = mutableMapOf<String, String>()
        var importes = 0
        v2.lignes("SELECT * FROM $table").forEach { l ->
            val referentiel = l.texteParmi("refRef", "referenceEvId")?.uuidDansApplication() ?: return@forEach
            val uuid = l.texteParmi("UUID")?.takeIf { it.isNotBlank() }
            if (uuid != null) referentiels[uuid.uuidNormalise()] = referentiel
            if (referentiel in nouveaux) lireOuNull(JOURNAL_V2, "Coefficient $uuid non repris") {
                val groupe = l.entierParmi("groupUUID", "group_uuid") ?: 0
                val nom = l.texteParmi("coefName", "description") ?: "Normal"
                referenceEvDao.insertCoefficient(
                    ReferenceEvCoefficientEntity(
                        uuid = uuid ?: "${referentiel}_${groupe}_${nom.take(16).replace(" ", "_")}",
                        referenceEvId = referentiel,
                        groupType = "k${groupe + 1}",
                        description = nom,
                        coef = l.reelParmi("value", "coef") ?: 1.0,
                        groupUUID = groupe
                    )
                )
                importes++
            }
        }
        if (importes > 0) reprise.journal("Coefficients importés: $importes")
        reprise.journal("Carte coef→référence construite: ${referentiels.size} entrées")
        return referentiels
    }

    /** Aperçu des tables dont le format change avec les versions, pour comprendre une reprise partielle. */
    private suspend fun journaliserFormats() {
        LegacyV2Mappings.nutrientTableLabels.keys.firstOrNull(v2::contient)?.let { table ->
            reprise.journal("Colonnes $table (ref): ${v2.colonnes(table).joinToString()}")
            lireOuNull(JOURNAL_V2, "Aperçu de $table") {
                reprise.journal("Valeurs distinctes unitKind dans $table: ${valeursDistinctes("unitKind", table)}")
                v2.lignes("SELECT unitKind, kind, kindrelative AS kindrel, value FROM $table LIMIT 5")
                    .forEachIndexed { i, l -> reprise.journal("  $table[$i]: ${l.decrire()}") }
            }
        }
        if (v2.contient("targetMethod")) {
            reprise.journal("Colonnes targetMethod: ${v2.colonnes("targetMethod").joinToString()}")
            lireOuNull(JOURNAL_V2, "Aperçu de targetMethod") {
                reprise.journal("targetMethod: ${v2.compter("targetMethod")} lignes")
                reprise.journal(
                    "Valeurs distinctes unit dans targetMethod: ${valeursDistinctes("unit", "targetMethod")}"
                )
                journaliserLignes("targetMethod", 5)
            }
        }
        if (v2.contient("method")) {
            reprise.journal("Colonnes method: ${v2.colonnes("method").joinToString()}")
            lireOuNull(JOURNAL_V2, "Aperçu de method") { journaliserLignes("method", 3) }
        }
    }

    private fun valeursDistinctes(colonne: String, table: String): List<String> =
        v2.lignes("SELECT DISTINCT $colonne FROM $table LIMIT 20").map { it.colonnes.values.first().toString() }

    private suspend fun journaliserLignes(table: String, nombre: Int) =
        v2.lignes("SELECT * FROM $table LIMIT $nombre")
            .forEachIndexed { i, l -> reprise.journal("  $table[$i]: ${l.decrire()}") }

    /** Besoins de chaque nouveau référentiel, dans les mêmes tables que les teneurs des aliments. */
    private suspend fun importerBesoins() {
        var importes = 0
        LegacyV2Mappings.nutrientTableLabels.filterKeys(v2::contient).forEach { (table, nutriments) ->
            v2.lignesOuVide("SELECT * FROM $table").forEach { l ->
                val besoin = besoin(l, table, nutriments) ?: return@forEach
                lireOuNull(JOURNAL_V2, "Besoin ${besoin.uuid} non repris") {
                    referenceEvDao.insertNutrient(besoin)
                    importes++
                }
            }
        }
        if (importes > 0) reprise.journal("Besoins nutritionnels importés: $importes")
    }

    private fun besoin(l: LigneV2, table: String, nutriments: Array<String>): ReferenceEvNutrientEntity? {
        val referentiel = l.texteParmi("refRef")?.uuidDansApplication()?.takeIf { it in nouveaux } ?: return null
        val rang = l.entierParmi("kind") ?: return null
        val niveau = l.entierParmi("kindrelative") ?: 0
        val base = l.entierParmi("unitKind", "unit", "uniteKind", "unite", "kindUnit", "unitReq") ?: 0
        return ReferenceEvNutrientEntity(
            uuid = "${referentiel}_${table}_${rang}_$niveau",
            referenceEvId = referentiel,
            nutrientCode = nutriments.getOrNull(rang) ?: return null,
            reflevel = LegacyV2Mappings.referenceLevelNames[niveau] ?: "MIN",
            quantite = l.reelParmi("value") ?: return null,
            uniteId = 0,
            uniteReqId = LegacyV2Mappings.unitRequirementIds[base] ?: base,
            biblioRefId = l.texteParmi("refBiblio")?.siUuid()
        )
    }
}

/** Référentiels introuvables cités en exemple dans le journal. */
private const val EXEMPLES_INTROUVABLES = 12

/**
 * Rattache les consultations à leur référentiel une fois tout repris : UUID traduit ou réécrit comme dans
 * l'application, puis, pour celles qui n'en ont pas, celui de leur premier coefficient connu ([coefficients]).
 */
internal suspend fun RepriseV2.rattacherConsultations(coefficients: Map<String, String>) {
    val consultationDao = base.consultationDao()
    val presents = base.referenceEvDao().getAllReferenceEv()
    val uuids = presents.map { it.uuid }.toSet()
    journal("Validation post-import: ${presents.size} références MP disponibles")
    if (presents.isNotEmpty()) {
        val exemples = presents.map { ReferentielV2(it.uuid, it.nom, it.maladie) }.exemples()
        journal("Exemples UUID références MP: $exemples")
    }
    val (rattachees, orphelines) =
        parLots(base.animalDao().getAllAnimals().map { it.uuid }, consultationDao::getConsultationsForAnimals)
            .partition { !it.referenceGeneraleId.isNullOrBlank() }
    verifierReferentiels(rattachees, consultationDao, uuids)
    if (coefficients.isEmpty()) return
    val retrouvees = orphelines.mapNotNull { c ->
        listOfNotNull(c.k1Id, c.k2Id, c.k3Id, c.k4Id, c.k5Id)
            .firstNotNullOfOrNull { coefficients[it.uuidNormalise()]?.takeIf(uuids::contains) }
            ?.let { c.copy(referenceGeneraleId = it) }
    }
    retrouvees.forEach { consultationDao.update(it) }
    if (retrouvees.isNotEmpty()) journal("Consultations liées via coef k1-k5: ${retrouvees.size}")
}

private suspend fun RepriseV2.verifierReferentiels(
    consultations: List<ConsultationEntity>, consultationDao: ConsultationDao, uuids: Set<String>
) {
    val parUuidNormalise = uuids.associateBy { it.uuidNormalise() }
    var traduits = 0
    var repares = 0
    val introuvables = mutableListOf<String>()
    consultations.forEach { c ->
        val traduit = c.referenceGeneraleId.orEmpty().uuidDansApplication()
        if (traduit != c.referenceGeneraleId) traduits++
        val exact = traduit.takeIf(uuids::contains) ?: parUuidNormalise[traduit.uuidNormalise()]?.also { repares++ }
        if (exact == null) introuvables += "${c.uuid} -> $traduit"
        val retenu = exact ?: traduit
        if (retenu != c.referenceGeneraleId) consultationDao.update(c.copy(referenceGeneraleId = retenu))
    }
    journal(
        "Validation post-import consultations: ${consultations.size} avec référence générale, " +
            "$traduits UUID legacy traduits, $repares UUID réparés, ${introuvables.size} références introuvables"
    )
    if (introuvables.isNotEmpty()) {
        journal(
            "Références générales introuvables exemples: " +
                introuvables.take(EXEMPLES_INTROUVABLES).joinToString()
        )
    }
}
