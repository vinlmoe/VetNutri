package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.AlimentRationEntity
import fr.vetbrain.vetnutri_mp.DataBase.AnimalEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationEntity
import fr.vetbrain.vetnutri_mp.DataBase.RationEntity
import fr.vetbrain.vetnutri_mp.DataBase.WeightEntity
import fr.vetbrain.vetnutri_mp.Utils.LegacyV2Mappings
import fr.vetbrain.vetnutri_mp.Utils.RaceCodeMapper
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

// Colonnes de CONSULTATIONS qui ont porté le référentiel général, puis ceux des maladies
private val COLONNES_REFERENTIEL = arrayOf(
    "referenceGeneraleId", "referenceId", "referenceEvId", "referenceUuid", "uuidReference", "refId", "refUUID",
    "RefString", "ref", "refRef", "dataRef", "refData", "dataRefUUID"
)
private val COLONNES_MALADIES = arrayOf(
    "referencesMaladies", "referencesMaladiesJson", "diseaseReferences", "diseaseReferenceIds", "diseaseRef",
    "refMaladie", "refMaladies", "refDisease", "refDiseases"
)

/** Consultations dont le journal détaille les référentiels trouvés. */
private const val CONSULTATIONS_DETAILLEES = 10

/** Animaux, pesées, consultations et rations de [v2] (Data-Anim.db). */
internal class ImportAnimauxV2(
    private val v2: BaseV2, private val reprise: RepriseV2, private val referentiels: ReferentielsV2
) {
    private val animalDao = reprise.base.animalDao()
    private val consultationDao = reprise.base.consultationDao()
    private val foodDao = reprise.base.foodDao()

    /** Identifiants des aliments en base, par leur forme en minuscules : VetNutri 2 ne garde pas toujours la casse. */
    private val aliments = mutableMapOf<String, String>()

    suspend fun importer() {
        reprise.journal("Tables Data-Anim.db: ${v2.tables.joinToString()}")
        if (v2.contient("ANIMALS")) importerAnimaux()
        if (v2.contient("Weight")) importerPesees()
        if (v2.contient("CONSULTATIONS")) importerConsultations()
        if (v2.contient("RATION")) importerRations()
    }

    private suspend fun importerAnimaux() {
        reprise.journal("Colonnes ANIMALS: ${v2.colonnes("ANIMALS").joinToString()}")
        val races = nomsDesRaces()
        val lignes = v2.lignes("SELECT * FROM ANIMALS")
        reprise.journal("${lignes.size} animaux trouvés")
        lignes.forEach { l ->
            reprise.essayer({ "Animal ${l["UUID"]}" }) {
                val animal = animal(l, races) ?: return@essayer
                if (animalDao.getAnimalById(animal.uuid) != null) {
                    reprise.animaux.ecartes++
                } else {
                    animalDao.insert(animal)
                    reprise.animaux.repris++
                }
            }
        }
        reprise.journal("Animaux importés: ${reprise.animaux.repris}, ignorés: ${reprise.animaux.ecartes}")
    }

    /** Noms des races par code, tels que l'ancienne base les enregistre ; vide si elle n'a pas cette table. */
    private suspend fun nomsDesRaces(): Map<String, String> {
        if (!v2.contient("breedName")) return emptyMap()
        reprise.journal("Colonnes breedName: ${v2.colonnes("breedName").joinToString()}")
        val noms = v2.lignesOuVide("SELECT * FROM breedName").mapNotNull { l ->
            val code = l.texteParmi("refBreed", "breed", "refRace", "race", "UUID", "id") ?: return@mapNotNull null
            l.texteParmi("value", "name", "nom", "label")?.let { code to it }
        }.toMap()
        reprise.journal("breedName pré-chargé: ${noms.size} races")
        return noms
    }

    private fun animal(l: LigneV2, races: Map<String, String>): AnimalEntity? {
        val espece = l.entier("specie")?.let(LegacyV2Mappings.speciesLabels::get) ?: l.texte("specie")
        return AnimalEntity(
            uuid = l.texte("UUID") ?: return null,
            nom = l.texte("name"),
            dead = l.entier("dead") == 1,
            id = l.texte("id"),
            sexId = l.entier("sex") ?: 0,
            specieId = espece,
            ownerName = l.texte("ownerName"),
            birthdate = l.texte("birthdate"),
            race = l.texte("race")?.let { RaceCodeMapper.resolveRaceCode(espece, it) ?: races[it] ?: it },
            summary = l.texte("summary")
        )
    }

    private suspend fun importerPesees() {
        v2.lignes("SELECT * FROM Weight").forEach { l ->
            reprise.essayer({ "Poids ${l["UUID"]}" }) {
                animalDao.insertWeight(
                    WeightEntity(
                        uuid = l.texte("UUID") ?: return@essayer,
                        refAnimal = l.texte("refAnimal") ?: return@essayer,
                        date = l.texte("date").orEmpty(),
                        value = l.reel("value") ?: 0.0
                    )
                )
                reprise.pesees.repris++
            }
        }
        reprise.journal("Poids importés: ${reprise.pesees.repris}")
    }

    /** Ligne de CONSULTATIONS et ses référentiels : [general], et [maladies] séparées par des virgules. */
    private class ConsultationV2(
        val uuid: String, val ligne: LigneV2, val liens: List<String>, val general: String?, val maladies: String?
    )

    private suspend fun importerConsultations() {
        val colonnes = v2.colonnes("CONSULTATIONS")
        reprise.journal("Colonnes CONSULTATIONS: ${colonnes.joinToString()}")
        reprise.journal(
            "Colonnes CONSULTATIONS contenant 'ref' ou 'uuid': " +
                colonnes.filter { it.contains("ref", ignoreCase = true) || it.contains("uuid", ignoreCase = true) }
                    .joinToString().ifBlank { "aucune" }
        )
        val liens = liensAuxReferentiels()
        val lignes = v2.lignes("SELECT * FROM CONSULTATIONS")
        reprise.journal("${lignes.size} consultations trouvées")
        val consultations = lignes.mapNotNull { l ->
            l.texte("UUID")?.let { consultation(it, l, liens[it].orEmpty()) }
        }
        consultations.take(CONSULTATIONS_DETAILLEES).forEach { reprise.journal(it.detail()) }

        val compte = reprise.consultations
        var ecarteesAvecReferentiel = 0
        var completees = 0
        consultations.forEach { c ->
            reprise.essayer({ "Consultation ${c.uuid}" }) {
                val presente = consultationDao.getConsultationById(c.uuid)
                if (presente == null) {
                    consultationDao.insert(c.entite() ?: return@essayer)
                    compte.repris++
                } else {
                    if (completer(presente, c)) completees++
                    if (c.general != null) ecarteesAvecReferentiel++
                    compte.ecartes++
                }
            }
        }
        val avecReferentiel = consultations.count { it.general != null }
        reprise.journal(
            "Références générales détectées dans CONSULTATIONS: " +
                "$avecReferentiel oui, ${consultations.size - avecReferentiel} non"
        )
        reprise.journal(
            "Consultations ignorées déjà présentes: ${compte.ecartes} (avec ref detectee=$ecarteesAvecReferentiel, " +
                "sans ref detectee=${compte.ecartes - ecarteesAvecReferentiel})"
        )
        if (completees > 0) {
            reprise.journal("Consultations déjà présentes complétées avec références: $completees")
        }
        reprise.journal("Consultations importées: ${compte.repris}, ignorées: ${compte.ecartes}")
    }

    /** Référentiels liés à chaque consultation par la table ReferenceDisease, que toutes les versions n'ont pas. */
    private suspend fun liensAuxReferentiels(): Map<String, List<String>> {
        if (!v2.contient("ReferenceDisease")) return emptyMap()
        reprise.journal("Colonnes ReferenceDisease: ${v2.colonnes("ReferenceDisease").joinToString()}")
        val liens = v2.lignes("SELECT * FROM ReferenceDisease").mapNotNull { l ->
            val consultation = l.renseigneParmi("idCons", "idConsult", "consultationId", "refConsult")
                ?: return@mapNotNull null
            l.renseigneParmi("refRef", "referenceId", "referenceEvId", "refId")?.let { consultation to it }
        }
        if (liens.isNotEmpty()) reprise.journal("Liens ReferenceDisease détectés: ${liens.size}")
        return liens.groupBy({ it.first }, { it.second })
    }

    /** Le référentiel général vient de sa colonne, sinon d'un lien, sinon de toute colonne qui en cite un. */
    private fun consultation(uuid: String, l: LigneV2, liensBruts: List<String>): ConsultationV2 {
        val liens = liensBruts.map { it.uuidDansApplication() }.distinct()
        val (generaux, deMaladie) = liens.partition { referentiels.estMaladie(it) == false }
        val general = l.renseigneParmi(*COLONNES_REFERENTIEL)?.uuidDansApplication()
            ?: generaux.firstOrNull()
            ?: referentiels.cites(l).map { it.second }
                .let { cites -> cites.firstOrNull { !it.maladie } ?: cites.firstOrNull() }
                ?.uuid?.uuidDansApplication()
        val maladies = l.listeParmi(*COLONNES_MALADIES).map { it.uuidDansApplication() } + deMaladie
        return ConsultationV2(
            uuid, l, liens, general, maladies.distinct().joinToString(",").takeIf { it.isNotBlank() }
        )
    }

    private fun ConsultationV2.detail(): String {
        fun colonnesRenseignees(noms: Array<String>) = noms.mapNotNull { nom ->
            ligne.renseigneParmi(nom)?.let { "$nom=$it" }
        }.joinToString().ifBlank { "aucune valeur detectee" }
        val cites = referentiels.cites(ligne).joinToString { (colonne, r) -> "$colonne=${r.designation}" }
        return "Consultation $uuid refs candidates: generale=[${colonnesRenseignees(COLONNES_REFERENTIEL)}], " +
            "maladies=[${colonnesRenseignees(COLONNES_MALADIES)}], uuidRefsConnus=[${cites.ifBlank { "aucun" }}], " +
            "liensReferenceDisease=${liens.joinToString().ifBlank { "aucun" }}, " +
            "retenueGenerale=$general, retenuesMaladies=$maladies"
    }

    /** Ajoute à une consultation déjà reprise les référentiels qui lui manquent ; vrai si elle a changé. */
    private suspend fun completer(presente: ConsultationEntity, c: ConsultationV2): Boolean {
        val general = presente.referenceGeneraleId?.takeIf { it.isNotBlank() }
        val maladies = presente.referencesMaladiesJson?.takeIf { it.isNotBlank() }
        val incomplete = (general == null && c.general != null) || (maladies == null && c.maladies != null)
        if (incomplete) {
            consultationDao.update(
                presente.copy(
                    referenceGeneraleId = general ?: c.general, referencesMaladiesJson = maladies ?: c.maladies
                )
            )
        }
        return incomplete
    }

    private fun ConsultationV2.entite(): ConsultationEntity? = with(ligne) {
        ConsultationEntity(
            uuid = uuid,
            idAnim = texte("idAnim") ?: return null,
            date = texte("date"),
            objectConsult = (this["objet"] ?: this["object"]) as? String,
            observation = texte("observation"),
            cRendu = texte("cRendu"),
            weight = reel("weight") ?: 0.0,
            idealWeight = reel("idealWeight") ?: 0.0,
            water = reel("water") ?: 0.0,
            bodyFat = reel("bodyFat") ?: 0.0,
            methodAnalysis = texte("methodAnalysis"),
            BCS = entier("BCS") ?: 0,
            k1Id = texte("k1Id"),
            k1Value = reel("k1Value") ?: 0.0,
            k2Id = texte("k2Id"),
            k2Value = reel("k2Value") ?: 0.0,
            k3Id = texte("k3Id"),
            k3Value = reel("k3Value") ?: 0.0,
            k4Id = texte("k4Id"),
            k4Value = reel("k4Value") ?: 0.0,
            k5Id = texte("k5Id"),
            k5Value = reel("k5Value") ?: 0.0,
            nLittle = entier("nLittle") ?: 0,
            pAdult = reel("pAdult") ?: 0.0,
            coefGes = entier("coefGes") ?: 0,
            coefLact = entier("coefLact") ?: 0,
            MCS = entier("MCS") ?: 0,
            referenceGeneraleId = general,
            referencesMaladiesJson = maladies,
            coefficientAjustement = reelParmi("coefficientAjustement", "coefAjustement", "ky") ?: 1.0
        )
    }

    private suspend fun importerRations() {
        val avecAliments = v2.rangeAlimentsDesRations()
        if (avecAliments) foodDao.getAllFoodIds().associateByTo(aliments) { it.lowercase() }
        v2.lignes("SELECT * FROM RATION").forEach { l ->
            try {
                val ration = ration(l) ?: return@forEach
                consultationDao.insertRation(ration)
                reprise.rations.repris++
                if (avecAliments) v2.lignes("SELECT * FROM FOOD WHERE RefRation = ?", ration.uuid).forEach { a ->
                    reprise.essayer({ "AlimentRation ${a["UUID"]}" }) { importerAliment(a, ration.uuid) }
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                // Ration orpheline : sa consultation n'existe plus
                val orpheline = e.message.orEmpty().let {
                    it.contains("FOREIGN KEY", ignoreCase = true) || it.contains("constraint", ignoreCase = true)
                }
                if (orpheline) reprise.rations.ecartes++ else reprise.noter("Ration ${l["UUID"]}", e)
            }
        }
        reprise.journal(
            "Rations importées: ${reprise.rations.repris}, ignorées (dont orphelines): ${reprise.rations.ecartes}"
        )
    }

    private fun ration(l: LigneV2): RationEntity? = RationEntity(
        uuid = l.texte("UUID") ?: return null,
        idConsult = l.texte("idConsult") ?: return null,
        name = l.texte("name"),
        coef = l.reel("coef") ?: 0.0,
        actual = l.entier("actual") == 1,
        number = l.entier("number") ?: 0,
        espece = l.entier("espece")?.let(LegacyV2Mappings.speciesLabels::get) ?: l.texte("espece"),
        description = l.texte("description")
    )

    /** Aliment [l] d'une ration. Si l'aliment de base dont il est la copie est inconnu, la copie en tient lieu. */
    private suspend fun importerAliment(l: LigneV2, ration: String) {
        val uuid = l.texte("UUID") ?: return
        val base = l.texte("RefAlimUnif") ?: uuid
        consultationDao.insertAlimentRation(
            AlimentRationEntity(
                uuid = uuid, refAlimUnif = aliments[base.lowercase()] ?: creerAliment(l, base, copie = uuid),
                refRation = ration, quantity = l.reel("quantity") ?: 0.0, refTarget = l.entier("refTarget") ?: 1
            )
        )
    }

    /** Crée l'aliment [uuid] d'après sa [copie], la ligne de ration [l], et rend son identifiant. */
    private suspend fun creerAliment(l: LigneV2, uuid: String, copie: String): String {
        foodDao.insertFood(l.aliment(uuid))
        val teneurs = v2.teneurs(source = copie, aliment = uuid)
        if (teneurs.isNotEmpty()) reprise.base.nutrientValueDao().insertNutrientValues(teneurs)
        aliments[uuid.lowercase()] = uuid
        return uuid
    }
}
