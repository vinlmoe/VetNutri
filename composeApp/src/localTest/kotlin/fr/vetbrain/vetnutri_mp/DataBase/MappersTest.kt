package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvLight
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SelectionRationsPrevision
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toAlimentEv
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toAlimentEvLight
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toData
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toFoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toNutrientValueEntities
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toNutrientValueMap
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toSupplementalVariableEntities
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Conversions entité ↔ modèle : aliments (zone sensible des imports), consultations, animaux et pesées. */
class MappersTest {

    private val aliment = AlimentEv(
        uuid = "a", group = GroupAlim.AutreCereal, typeAliment = FoodKind.BARF, ingredients = "Maïs", price = 1.5,
        categPrice = "b",
        brand = "Marque", gamme = "Gamme", nom = "Nom", consistent = true, cont = ContEnum.SACHET, quantInt = 4.0,
        deprecated = true,
        dataB = "VF24", lastUpdateDate = "2026-01-02", imageRef = "i.png", especes = mutableListOf("CHIEN", "Licorne"),
        indicat = mutableListOf(AlimIndic.OBES, AlimIndic.AUTRE), rationUUID = "ration"
    )
    private val entite = FoodEntity(
        uuid = "a", groupAlim = GroupAlim.AutreCereal.ordinal, typeAlim = FoodKind.BARF.ordinal, ingredients = "Maïs",
        price = 1.5,
        categPrice = "b", brand = "Marque", gamme = "Gamme", cont = "SACHET", unitPres = 0, quantityPres = 4.0,
        version = 1, date = "",
        nameDef = "Nom", consistent = 1, deprecated = 1, DataB = "VF24", RefRation = "ration",
        especesJson = "CHIEN,Licorne",
        indicationsJson = "OBES,AUTRE", name = "Nom", quantite = 4.0, lastUpdateDate = "2026-01-02", imageRef = "i.png"
    )

    @Test
    fun aliment_versEntiteEtRetour() {
        assertEquals(entite, aliment.toFoodEntity())
        assertEquals(aliment, entite.toAlimentEv())
        assertEquals(
            AlimentEvLight(
                "a", "Nom", "Marque", GroupAlim.AutreCereal, FoodKind.BARF, "Gamme", listOf("CHIEN", "Licorne"),
                listOf(AlimIndic.OBES, AlimIndic.AUTRE), true, "VF24"
            ),
            entite.toAlimentEvLight()
        )
    }

    @Test
    fun alimentVide_valeursParDefaut() {
        val vide = AlimentEv(uuid = "v", rationUUID = " ").toFoodEntity()
        assertEquals(
            FoodEntity(
                uuid = "v", groupAlim = 0, typeAlim = 0, ingredients = "", price = 0.0, categPrice = "", brand = "",
                gamme = "",
                cont = "NO", unitPres = 0, quantityPres = 0.0, version = 1, date = "", nameDef = "", consistent = 0,
                deprecated = 0,
                DataB = "", RefRation = ""
            ),
            vide
        )
        assertEquals(
            AlimentEv(
                uuid = "v", group = GroupAlim.entries[0], typeAliment = FoodKind.entries[0], ingredients = "",
                price = 0.0,
                categPrice = "", brand = "", gamme = "", nom = "", cont = ContEnum.NO, quantInt = 0.0, dataB = "",
                rationUUID = ""
            ),
            vide.toAlimentEv()
        )
    }

    /** Anciens formats : tableaux JSON écrits par l'import, étiquettes, codes inconnus et ordinaux hors limites. */
    @Test
    fun entiteDUnAncienFormat_especesEtIndicationsNettoyees() {
        val ancienne = entite.copy(
            especesJson = "[\"DOG\",\"1\", cheval ,\"\",\"Licorne\"]",
            indicationsJson = "[\"Obésité\",\"uro\",\"inconnue\",\"28\"], autre ",
            groupAlim = 9999, typeAlim = -1, cont = "bidon", RefRation = null, consistent = 2, deprecated = 2
        )
        val especes = listOf("CHIEN", "CHAT", "CHEVAL", "Licorne")
        val indications = listOf(AlimIndic.OBES, AlimIndic.URO, AlimIndic.MRC, AlimIndic.AUTRE)
        val lu = ancienne.toAlimentEv()
        assertEquals(especes, lu.especes)
        assertEquals(indications, lu.indicat)
        assertNull(lu.group)
        assertNull(lu.typeAliment)
        assertEquals(ContEnum.NO, lu.cont)
        assertEquals("", lu.rationUUID)
        assertEquals(false, lu.consistent || lu.deprecated)
        val leger = ancienne.toAlimentEvLight()
        assertEquals(especes, leger.especes)
        assertEquals(indications, leger.indicat)
        assertNull(leger.group)
        assertNull(leger.typeAliment)
    }

    @Test
    fun especesDeLaTable_seulementSansListeDansLaFiche() {
        val lignes = listOf("[\"DOG\"]", " ", "Licorne").map { EspeceAlimentEntity(refAliment = "a", espece = it) }
        assertEquals(listOf("CHIEN", "Licorne"), entite.copy(especesJson = null).toAlimentEv(especes = lignes).especes)
        assertEquals(listOf("CHIEN", "Licorne"), entite.copy(especesJson = "").toAlimentEv(especes = lignes).especes)
        assertEquals(listOf("CHAT"), entite.copy(especesJson = "CHAT").toAlimentEv(especes = lignes).especes)
    }

    @Test
    fun valeursNutritionnelles_zeroConserveNegativeEcarteeInconnuPersonnel() {
        val personnel = CustomNutrient.fromRaw("Zinc chélaté X", "mg")
        val valeurs: Map<Nutrient, NutrientQuantity> = mapOf(
            NutrientMain.PROTEINE to NutrientQuantity(25.5, "BUg"), NutrientMain.LIPIDE to NutrientQuantity(0.0, "BUg"),
            NutrientMain.CENDRE to NutrientQuantity(-0.1, "BUg"), personnel to NutrientQuantity(3.0, "BUmg")
        )
        val lignes = listOf(
            NutrientValueEntity("a", "PROTEINE", 25.5), NutrientValueEntity("a", "LIPIDE", 0.0),
            NutrientValueEntity("a", personnel.label, 3.0)
        )
        assertEquals(lignes, valeurs.toNutrientValueEntities("a"))

        // Relecture : la quantité porte l'étiquette enregistrée, un nutriment inconnu devient personnel
        val relues = lignes.toNutrientValueMap()
        assertEquals(
            listOf(NutrientMain.PROTEINE.label, NutrientMain.LIPIDE.label, personnel.label),
            relues.keys.map { it.label }
        )
        assertEquals(NutrientQuantity(25.5, "PROTEINE"), relues[NutrientMain.PROTEINE])
        assertEquals(listOf(25.5, 0.0, 3.0), relues.values.map { it.value })
    }

    private val conseil = HtmlSection(
        "h", "Titre", RichTextContent(),
        createdAt = Instant.fromEpochSeconds(1), updatedAt = Instant.fromEpochSeconds(2)
    )

    @Test
    fun consultationComplete_versEntiteEtRetour() {
        val consultation = ConsultationEv(
            uuid = "c", idAnim = "animal", date = LocalDate(2026, 3, 10), objectConsult = "Objet", observation = "Obs",
            cRendu = "CR",
            weight = 32.0, idealWeight = 27.0, water = 1.0, bodyFat = 20.0, methodAnalysis = "DEXA", BCS = 7,
            k1Id = "1", k1Value = 0.8, k2Id = "2", k2Value = 0.9, k3Id = "3", k3Value = 1.1, k4Id = "4", k4Value = 1.2,
            k5Id = "5", k5Value = 1.3,
            nLittle = 4, pAdult = 30.0, coefGes = 2, coefLact = 3, MCS = 1, referenceGeneraleId = "ref",
            referencesMaladies = mutableListOf("m1", "m2"), keywordIds = mutableListOf("mot"),
            coefficientAjustement = 0.9,
            prescriptionAnamnese = "A", prescriptionExamenClinique = "E", prescriptionFacteurNutritionnelClef = "F",
            prescriptionAdditionalText = "T", prescriptionSelectedConseilIds = mutableListOf("h"),
            prescriptionLocalHtmlSections = mutableListOf(conseil), prescriptionSelectedRationIds = mutableListOf("r"),
            typeConsultation = TypeConsultation.EVOLUTIVE, profilEvolutif = ProfilEvolutif.entries.first(),
            selectionPrevisionPoids = SelectionRationsPrevision(listOf("r"), listOf("p"), true)
        )
        assertEquals(consultation, consultation.toEntity().toData())
    }

    @Test
    fun consultationVide_lueSansValeurs() {
        val entite = ConsultationEv(uuid = "c", idAnim = "animal", prescriptionAnamnese = "  ").toEntity()
        assertEquals(
            listOf<Any?>("", 0.0, 0, "", 0.0, "[]", "[]", "[]", "", "", ""),
            listOf(
                entite.date, entite.weight, entite.BCS, entite.k1Id, entite.k1Value,
                entite.prescriptionSelectedConseilIdsJson,
                entite.prescriptionLocalHtmlSectionsJson, entite.prescriptionSelectedRationIdsJson,
                entite.referencesMaladiesJson,
                entite.keywordsJson, entite.prescriptionAnamnese
            )
        )
        assertEquals(ConsultationEv(uuid = "c", idAnim = "animal"), entite.toData())
        // Contenus illisibles : ignorés, sans faire perdre la consultation
        val abimee = entite.copy(
            date = "hier", prescriptionSelectedConseilIdsJson = "{", prescriptionLocalHtmlSectionsJson = "{",
            prescriptionSelectedRationIdsJson = null, weightForecastJson = "{", referencesMaladiesJson = null,
            keywordsJson = null
        )
        assertEquals(ConsultationEv(uuid = "c", idAnim = "animal"), abimee.toData())
    }

    @Test
    fun variablesDUneEtape_sansValeurZeroSansVariableEcartee() {
        val etape = Ration(
            uuid = "r", idConsult = "c",
            suppVarp = mutableListOf(SupplementalvariableP(VariableKind.LitterSize), SupplementalvariableP())
        )
        assertEquals(
            listOf(
                RationSupplementalVariableEntity(
                    idRation = "r", variableKind = VariableKind.LitterSize.uuid, value = 0.0
                )
            ),
            etape.toSupplementalVariableEntities()
        )
    }

    @Test
    fun animal_datesIllisibles() {
        val entite = AnimalEv(uuid = "a", nom = "Rex", specieId = "DOG").toEntity()
        assertEquals("", entite.birthdate)
        assertNull(entite.toData().birthdate)
        assertNull(entite.copy(birthdate = "hier").toData().birthdate)
        assertEquals(LocalDate(2019, 4, 2), entite.copy(birthdate = "2019-04-02").toData().birthdate)
        assertEquals(
            listOf(LocalDate(2026, 1, 10), LocalDate(2000, 1, 1), LocalDate(2000, 1, 1)),
            listOf("2026-01-10", "", "hier").map { WeightEntity("p", "a", it, 3.0).toData().date }
        )
    }
}
