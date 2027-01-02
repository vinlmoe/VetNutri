package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toData
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json

/**
 * Troupeau : types d'animaux et paramètres par consultation dans tous les formats JSON (colonnes Room, export API),
 * espèces des groupes et de la fiche ; les anciens fichiers sans ces champs restent des individus.
 */
class TroupeauJsonTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val types = listOf(
        TypeAnimalTroupeau(
            id = "t-lait", nom = "Juments suitées", nombre = 40, poids = 650.0, espece = Espece.CHEVAL.name,
            race = "Percheron", sexId = Sex.FEMELLE_ENTIERE.id
        ),
        TypeAnimalTroupeau(id = "t-tar", nom = "Juments taries", nombre = 8, poids = 700.0, espece = Espece.CHEVAL.name)
    )

    private val parametres = listOf(
        ParametresTypeTroupeau(
            typeId = "t-lait", nombre = 38, poids = 640.0, referenceId = "ref-lait", k = 1.15,
            variables = mapOf("L" to 30.0), bcs = 3.25
        ),
        ParametresTypeTroupeau(typeId = "t-tar", nombre = 9, poids = 710.0, referenceId = "ref-entretien")
    )

    private fun troupeau() = AnimalEv(
        uuid = "a-herd", nom = "Élevage Martin", typesTroupeau = types.toMutableList(),
        consultations = mutableListOf(
            ConsultationEv(
                uuid = "c-herd", idAnim = "a-herd", date = LocalDate(2026, 10, 10),
                parametresTroupeau = parametres.toMutableList()
            )
        )
    )

    /** [animal] exporté en JSON puis relu. */
    private fun parApi(animal: AnimalEv): AnimalEv {
        val texte = json.encodeToString(AnimalApi.serializer(), animal.toApi())
        return json.decodeFromString(AnimalApi.serializer(), texte).toDomain()
    }

    private fun typesLus(texte: String?) = assertNotNull(TroupeauJson.typesDepuisJson(texte))

    @Test
    fun troupeauJson_allerRetourDesTypesEtDesParametres() {
        assertEquals(types, typesLus(TroupeauJson.typesVersJson(types)))
        assertEquals(parametres, TroupeauJson.parametresDepuisJson(TroupeauJson.parametresVersJson(parametres)))
    }

    @Test
    fun troupeauJson_individuEtParametresVides() {
        // Individu : colonne NULL ; troupeau sans type : liste vide (reste un troupeau)
        assertNull(TroupeauJson.typesVersJson(null))
        assertNull(TroupeauJson.typesDepuisJson(null))
        assertNull(TroupeauJson.typesDepuisJson(""))
        assertTrue(typesLus(assertNotNull(TroupeauJson.typesVersJson(emptyList()))).isEmpty())
        // Aucun paramètre : colonne NULL, relue en liste vide
        assertNull(TroupeauJson.parametresVersJson(emptyList()))
        assertTrue(TroupeauJson.parametresDepuisJson(null).isEmpty())
        assertTrue(TroupeauJson.parametresDepuisJson("  ").isEmpty())
    }

    @Test
    fun troupeauJson_valeursParDefautEtClesInconnues() {
        val types = typesLus("""[{"id":"t1","nom":"Brebis","champFutur":true}]""")
        assertEquals(TypeAnimalTroupeau(id = "t1", nom = "Brebis", nombre = 1, poids = 0.0), types.single())
        val p = TroupeauJson.parametresDepuisJson("""[{"typeId":"t1"}]""").single()
        assertEquals(ParametresTypeTroupeau(typeId = "t1"), p)
        assertEquals(1, p.nombre)
        assertEquals(1.0, p.k)
        assertNull(p.referenceId)
        assertTrue(p.variables.isEmpty())
    }

    @Test
    fun troupeauJson_contenuIllisible_neFaitPasPlanter() {
        // Un troupeau dont le JSON est abîmé reste un troupeau (sans type) plutôt qu'un individu
        assertTrue(typesLus("{pas du json").isEmpty())
        assertTrue(TroupeauJson.parametresDepuisJson("[{\"nombre\":2}]").isEmpty())
    }

    @Test
    fun entites_allerRetourAnimalEtConsultation() {
        val animal = troupeau()
        val entite = animal.toEntity()
        assertNotNull(entite.herdTypesJson)
        val relu = entite.toData()
        assertTrue(relu.estTroupeau)
        assertEquals(types, relu.typesTroupeau?.toList())
        assertEquals(48, relu.effectifTroupeau)

        val consultation = animal.consultations.single()
        val entiteConsultation = consultation.toEntity()
        assertNotNull(entiteConsultation.herdParamsJson)
        assertEquals(parametres, entiteConsultation.toData().parametresTroupeau)
    }

    @Test
    fun entites_individu_colonnesNulles() {
        val individu = AnimalEv(uuid = "a-ind", nom = "Rex")
        assertNull(individu.toEntity().herdTypesJson)
        assertFalse(individu.toEntity().toData().estTroupeau)
        val consultation = ConsultationEv(uuid = "c-ind", idAnim = "a-ind")
        assertNull(consultation.toEntity().herdParamsJson)
        assertTrue(consultation.toEntity().toData().parametresTroupeau.isEmpty())
    }

    @Test
    fun api_allerRetourParChaineJson() {
        val texte = json.encodeToString(AnimalApi.serializer(), troupeau().toApi())
        assertTrue("herdTypes" in texte && "herdParameters" in texte, texte)
        val relu = json.decodeFromString(AnimalApi.serializer(), texte).toDomain()
        assertTrue(relu.estTroupeau)
        assertEquals(types, relu.typesTroupeau?.toList())
        assertEquals(parametres, relu.consultations.single().parametresTroupeau)
        assertEquals(mapOf("L" to 30.0), relu.consultations.single().parametresTroupeau.first().variables)
    }

    @Test
    fun api_enveloppeComplete() {
        val enveloppe = ApiEnvelope(
            version = "test", generatedAtEpochMs = 0L,
            animals = listOf(troupeau().toApi(), AnimalEv(uuid = "a-ind").toApi())
        )
        val texte = json.encodeToString(ApiEnvelope.serializer(), enveloppe)
        val relus = json.decodeFromString(ApiEnvelope.serializer(), texte).animals.map { it.toDomain() }
        assertEquals(mapOf("a-herd" to true, "a-ind" to false), relus.associate { it.uuid to it.estTroupeau })
    }

    @Test
    fun api_ancienExportSansChampsTroupeau_resteUnIndividu() {
        val ancien = """
            {"uuid":"old","name":"Rex","isDead":false,"sexId":0,"specieId":"CHIEN","ownerName":"",
            "breed":"","summary":"","consultations":[{"uuid":"c-old","rations":[]}]}
        """
        val relu = json.decodeFromString(AnimalApi.serializer(), ancien).toDomain()
        assertFalse(relu.estTroupeau)
        assertNull(relu.typesTroupeau)
        assertTrue(relu.consultations.single().parametresTroupeau.isEmpty())
    }

    @Test
    fun groupes_especeRaceSexeSurviventAuxFormats() {
        val animal = troupeau()
        val attendu = Triple(Espece.CHEVAL, "Percheron", Sex.FEMELLE_ENTIERE)
        for ((format, relu) in listOf("Room" to animal.toEntity().toData(), "API" to parApi(animal))) {
            val groupe = assertNotNull(relu.typesTroupeau, format).first()
            assertEquals(attendu, Triple(groupe.especeEnum(), groupe.race, groupe.sexe()), format)
        }
    }

    @Test
    fun groupes_ancienJsonSansEspece_prendLEspeceDeLaFiche() {
        val groupe = typesLus("""[{"id":"t1","nom":"Adultes","nombre":3,"poids":60.0}]""").single()
        assertNull(groupe.espece)
        assertNull(groupe.especeEnum())
        assertEquals("", groupe.race)
        assertNull(groupe.sexe())
        val fiche = AnimalEv(specieId = Espece.CHAT.label, typesTroupeau = mutableListOf(groupe))
        assertEquals(Espece.CHAT, fiche.especeDuGroupe(groupe))
        // Espèce écrite par une version plus récente : ni plantage, ni espèce de la fiche prise à sa place
        val futur = groupe.copy(espece = "ESPECE_FUTURE")
        assertEquals(Espece.INCONNUE, futur.especeEnum())
        assertEquals(Espece.INCONNUE, fiche.especeDuGroupe(futur))
        assertEquals("ESPECE_FUTURE", fiche.copy(typesTroupeau = mutableListOf(futur)).avecEspeceDuTroupeau().specieId)
        assertNull(groupe.copy(sexId = 999).sexe())
    }

    @Test
    fun troupeauMixte_especesDesGroupesEtEspeceDeLaFiche() {
        fun chien(vararg groupes: TypeAnimalTroupeau) =
            AnimalEv(specieId = Espece.CHIEN.label, typesTroupeau = mutableListOf(*groupes))

        val mixte = chien(
            TypeAnimalTroupeau(id = "o", nom = "Lapines", espece = Espece.LAPIN.name),
            TypeAnimalTroupeau(id = "c", nom = "Furets", espece = Espece.FURET.name),
            TypeAnimalTroupeau(id = "o2", nom = "Lapereaux", espece = Espece.LAPIN.name)
        )
        assertEquals(listOf(Espece.LAPIN, Espece.FURET), mixte.especesTroupeau())
        // La fiche garde l'espèce du premier groupe (écrans communs)
        assertEquals(Espece.LAPIN, mixte.avecEspeceDuTroupeau().getEspece())
        // Individu, ou groupes sans espèce : fiche inchangée
        assertEquals(Espece.CHIEN, AnimalEv(specieId = Espece.CHIEN.label).avecEspeceDuTroupeau().getEspece())
        val sansEspece = chien(TypeAnimalTroupeau(nom = "A"))
        assertEquals(Espece.CHIEN, sansEspece.avecEspeceDuTroupeau().getEspece())
        assertEquals(listOf(Espece.CHIEN), sansEspece.especesTroupeau())
    }

    @Test
    fun etatDuTroupeau_necConserveeEtAbsenteDesAnciensJson() {
        val relus = TroupeauJson.parametresDepuisJson(TroupeauJson.parametresVersJson(parametres))
        assertEquals(3.25, relus.first().bcs)
        assertNull(relus.last().bcs)
        assertNull(TroupeauJson.parametresDepuisJson("""[{"typeId":"t1","nombre":5}]""").single().bcs)
        assertEquals(3.25, parApi(troupeau()).consultations.single().parametresTroupeau.first().bcs)
    }
}
