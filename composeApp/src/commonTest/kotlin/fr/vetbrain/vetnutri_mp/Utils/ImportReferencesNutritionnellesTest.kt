package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConformiteStatus
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.calculerConformite
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Import des référentiels nutritionnels (.vbnr.json) : lecture sans base de données. */
class ImportReferencesNutritionnellesTest {

    @AfterTest
    fun nettoyer() = ImportUtils.clearResolutionsProblematiques()

    private val biblio = """
        {"UUID": "bib-1", "firstAuthor": "NRC", "year": 2006,
         "completeRef": "Nutrient Requirements of Dogs and Cats", "consistent": 1}
    """.trimIndent()

    private fun besoin(
        nutrient: String,
        quantity: Double,
        level: String = "MIN",
        unit: String = "G",
        unitRequirement: String = "MCAL",
        biblioRef: String = """{"UUID": "bib-1"}"""
    ) = """{"nutrient": "$nutrient", "referenceLevel": "$level", "quantity": $quantity,
            "unit": "$unit", "unitRequirement": "$unitRequirement", "bibliographicReference": $biblioRef}"""

    private fun equation(uuid: String, name: String, kind: String) = """
        {"UUID": "$uuid", "name": "$name", "equationScript": "130 * BW^0.75", "kind": $kind,
         "Specie": "CHIEN", "bib": $biblio}
    """.trimIndent()

    private fun referentiel(
        reference: String = """{"UUID": "ref-1", "nom": "Chien adulte NRC", "species": "CHIEN", "sPhysio": "ADULTE"}""",
        equations: List<String> = emptyList(),
        besoins: List<String> = emptyList()
    ) = """
        {"reference": $reference,
         "allEquations": [${equations.joinToString(",")}],
         "allBibliographicReferences": [$biblio],
         "nutrientRequirements": [${besoins.joinToString(",")}]}
    """.trimIndent()

    private fun lire(json: String) = ImportUtils.lireReferencesNutritionnelles(json)

    /** Référentiel lu dans un fichier qui n'a que ces [besoins]. */
    private fun lireBesoins(vararg besoins: String) = lire(referentiel(besoins = besoins.toList())).single()

    private fun ReferenceEv.unite(nutriment: Nutrient) = obtenirNutrimentRef(nutriment, Reflevel.MIN)?.uniteReq

    @Test
    fun referenceComplete_identiteEspeceEtBesoins() {
        val besoins = listOf(besoin("PROTEINE", 45.0), besoin("CA", 1.25), besoin("CA", 6.25, level = "MAX"))
        val ref = lire("[${referentiel(besoins = besoins)}]").single()

        assertEquals("ref-1", ref.uuid)
        assertEquals("Chien adulte NRC", ref.nom)
        assertEquals(Espece.CHIEN, ref.espece)
        assertEquals(StadePhysio.ADULTE, ref.stadePhysio)
        assertEquals(false, ref.maladie)
        assertEquals(45.0, ref.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(1.25, ref.obtenirNutriment(NutrientMacro.CAL, Reflevel.MIN))
        assertEquals(6.25, ref.obtenirNutriment(NutrientMacro.CAL, Reflevel.MAX))
    }

    @Test
    fun objetUniqueAccepteCommeTableau() {
        assertEquals(1, lire(referentiel()).size)
    }

    @Test
    fun besoinParKgDePoidsMetabolique_resteParPoidsMetabolique() {
        // KGMW, par kg de poids métabolique, à ne pas lire comme KGBW, par kg de poids vif : le besoin serait
        // faussé dès que le poids dépasse 1 kg
        val ref = lireBesoins(
            besoin("PROTEINE", 4.95, unitRequirement = "KGMW"),
            besoin("CA", 0.13, unitRequirement = "KGBW"),
            besoin("NA", 0.2, unitRequirement = "MCAL"),
            besoin("K", 1.0, unitRequirement = "PERC")
        )

        assertEquals(UnitReqEnum.PERMS, ref.unite(NutrientMain.PROTEINE))
        assertEquals(UnitReqEnum.PERKG, ref.unite(NutrientMacro.CAL))
        assertEquals(UnitReqEnum.PERKCAL, ref.unite(NutrientMacro.NA))
        assertEquals(UnitReqEnum.RATIO, ref.unite(NutrientMacro.K))
    }

    @Test
    fun quantiteEnMilligrammes_rameneeAlUniteDuNutriment() {
        // Potassium exprimé en g dans l'application : 1 500 mg → 1,5 g (et non 1 500 g)
        val ref = lireBesoins(besoin("K", 1500.0, unit = "MG"), besoin("NA", 0.5, unit = "NO"))

        assertEquals(1.5, ref.obtenirNutriment(NutrientMacro.K, Reflevel.MIN), 1e-9)
        assertEquals(0.5, ref.obtenirNutriment(NutrientMacro.NA, Reflevel.MIN), 1e-9)
    }

    @Test
    fun niveauxDeReference_codesNomsEtLibelles() {
        val ref = lireBesoins(
            besoin("PROTEINE", 1.0, level = "1"),
            besoin("CA", 2.0, level = "MAXIMUM"),
            besoin("NA", 3.0, level = "OPTIMIN"),
            besoin("K", 4.0, level = "optimumMax")
        )

        assertEquals(1.0, ref.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MAX))
        assertEquals(2.0, ref.obtenirNutriment(NutrientMacro.CAL, Reflevel.MAX))
        assertEquals(3.0, ref.obtenirNutriment(NutrientMacro.NA, Reflevel.OPTIMIN))
        assertEquals(4.0, ref.obtenirNutriment(NutrientMacro.K, Reflevel.OPTIMAX))
    }

    @Test
    fun equations_rangeesSelonLeurType() {
        val ref = lire(referentiel(equations = listOf(
            equation("eq-bee", "BEE chien adulte", "0"),
            equation("eq-mw", "Poids métabolique", "\"MW\""),
            equation("eq-dec", "Densité commercial", "1"),
            equation("eq-der", "Densité ration ménagère", "\"ENERGYDENSITY\""),
            equation("eq-comp", "Taurine", "\"COMPLEMENTARY_NUTRIENT\""),
            equation("eq-enercomp", "Énergie complémentaire", "6")
        ))).single()

        assertEquals("eq-bee", ref.equationBEE?.uuid)
        assertEquals("eq-mw", ref.equationBW?.uuid)
        assertEquals("eq-dec", ref.equationDEcom?.uuid)
        assertEquals("eq-der", ref.equationDEraw?.uuid)
        val autres = ref.equationsNut.associate { it.uuid to it.kind }
        assertEquals(EquationKind.COMPLEMENTARY_NUTRIENT, autres["eq-comp"])
        assertEquals(EquationKind.ENERCOMP, autres["eq-enercomp"])
        assertEquals("NRC", ref.equationBEE?.bib?.firstAuthor)
    }

    @Test
    fun bibliographie_parObjetOuParIdentifiant() {
        val ref = lireBesoins(
            besoin("PROTEINE", 45.0),
            besoin("CA", 1.25, biblioRef = "\"bib-1\""),
            besoin("NA", 0.2, biblioRef = "null")
        )
        fun auteur(nutriment: Nutrient) = ref.obtenirNutrimentRef(nutriment, Reflevel.MIN)?.biblio?.firstAuthor

        assertEquals("NRC", auteur(NutrientMain.PROTEINE))
        assertEquals("NRC", auteur(NutrientMacro.CAL))
        assertEquals("", auteur(NutrientMacro.NA).orEmpty())
    }

    @Test
    fun maladieEtStade_detectesDepuisLeNom() {
        val references = listOf(
            """{"UUID": "r1", "nom": "Chiot en croissance", "species": "DOG", "sPhysio": "ADULTE"}""",
            """{"UUID": "r2", "nom": "Insuffisance rénale chat", "species": "CAT"}""",
            """{"UUID": "r3", "nom": "Mucocèle", "species": "CHIEN", "disease": true,
                "nameDisease": "Mucocèle biliaire"}"""
        )
        val refs = lire(references.joinToString(",", "[", "]") { referentiel(reference = it) })

        assertEquals(StadePhysio.CROISSANCE, refs[0].stadePhysio)
        assertEquals(Espece.CHAT, refs[1].espece)
        assertTrue(refs[1].maladie)
        assertEquals("Mucocèle biliaire", refs[2].nomMaladie)
    }

    @Test
    fun coefficientsK_nomsEtValeursDedupliques() {
        val ref = lire(referentiel(reference = """
            {"UUID": "ref-k", "nom": "Chien", "species": "CHIEN", "namek1": "Activité",
             "modk1": [{"description": "Sédentaire", "coef": 0.8}, {"description": "Actif", "coef": 1.2},
                       {"description": "Actif", "coef": 1.2}]}
        """.trimIndent())).single()

        assertEquals("Activité", ref.nomk1)
        // « Normal » (1,0) est le coefficient par défaut de toute référence
        assertEquals(
            listOf("Normal" to 1.0, "Sédentaire" to 0.8, "Actif" to 1.2),
            ref.modk1.map { it.description to it.coef }
        )
    }

    /** Noms que les fichiers V2 donnent à un même nutriment ; l'étiquette attendue est la première colonne. */
    @Test
    fun nomsDeNutriment_reconnusSansApproximation() {
        val noms = mapOf(
            "MG" to "MG MAGNESIUM",
            "CAL" to "CA CALCIUM",
            "PHOS" to "P PHOSPHORE PHOSPHORUS",
            "NA" to "NA SODIUM",
            "K" to "K POTASSIUM",
            "CHL" to "CL CHLORE CHLORIDE",
            "FE" to "FE IRON FER",
            "ZN" to "ZN ZINC",
            "CU" to "CU COPPER CUIVRE",
            "MN" to "MN MANGANESE",
            "I" to "I IODE IODINE",
            "SE" to "SE SELENIUM",
            "METHCYS" to "METHCYS METH+CYS MET+CYS METHIONINE_CYSTEINE",
            "PHENTYR" to "PHENTYR PHEN+TYR PHE+TYR PHENYLALANINE_TYROSINE",
            "TRYPTOPHANE" to "TRYPTOPHAN TRYPTOPHANE TRY",
            "LYSINE" to "LYSINE LYS",
            "METHIONINE" to "METHIONINE MET",
            "CYSTEINE" to "CYSTEINE CYS",
            "PHENYLALANINE" to "PHENYLALANINE PHE",
            "TYROSINE" to "TYROSINE TYR",
            "LEUCINE" to "LEUCINE LEU",
            "ISOLEUCINE" to "ISOLEUCINE ILE",
            "VALINE" to "VALINE VAL",
            "THREONINE" to "THREONINE THR",
            "HISTIDINE" to "HISTIDINE HIS",
            "ARGININE" to "ARGININE ARG",
            "VITB1" to "VITB1 THIAMINE THIAMIN",
            "VITB2" to "VITB2 RIBOFLAVINE RIBOFLAVIN",
            "VITB3" to "VITB3 NIACINE NIACIN VITPP",
            "VITB5" to "VITB5 PANTOTHENIC PANTOTHENIC_ACID",
            "VITB6" to "VITB6 PYRIDOXINE PYRIDOXIN",
            "VITB9" to "VITB9 FOLATE FOLIC_ACID",
            "VITB12" to "VITB12 COBALAMIN CYANOCOBALAMIN",
            "VITA" to "VITA VITAMIN_A",
            "VITD" to "VITD CHOLECALCIFEROL VITAMIN_D",
            "VITE" to "VITE TOCOPHEROL VITAMIN_E",
            "VITK" to "VITK PHYLLOQUINONE VITAMIN_K",
            "VITC" to "VITC ASCORBIC VITAMIN_C",
            "CHOLINE" to "CHOLINE",
            "CAP" to "PCA P/CA PHOSPHOCALCIUM",
            "O6O3" to "O6O3 O6/O3 OMEGA6OMEGA3",
            "ZNCU" to "ZNCU ZN/CU ZINCCOPPER",
            "AG204" to "AG204",
            "AG183" to "AG183 ALA",
            "AG205" to "AG205 EPA",
            "AG182" to "AG182 LINOLEIC LINOLEIQUE",
            "O3" to "O3 OMEGA3",
            "O6" to "O6 OMEGA6",
            "EPADHA" to "EPADHA EPA+DHA",
            "PROTEINE" to "PROTEINE PROTEIN",
            "LIPIDE" to "LIPIDE LIPIDES FAT",
            "GLUCIDE" to "GLUCIDE GLUCIDES CARBOHYDRATE",
            "CELLULOSE" to "FIBRE FIBRES FIBER CELLULOSE",
            "AMIDON" to "AMIDON STARCH",
            "SUCRE" to "SUCRE SUGAR",
            "HUMIDITE" to "HUMIDITE MOISTURE",
            "CENDRE" to "CENDRE ASH",
            "ENA" to "ENA NFE",
            "VITB8" to "VITB8 VITBIOTIN VIT_B8"
        )
        noms.forEach { (label, alias) ->
            alias.split(" ").flatMap { listOf(it, it.lowercase()) }.forEach { nom ->
                val ref = lireBesoins(besoin(nom, 1.0, unit = "NO"))
                assertEquals(listOf(label), ref.getRefMapMin().values.map { it.nutrient.label }, nom)
            }
        }
    }

    /** Noms voisins de deux nutriments : rangé sous l'autre, l'un écraserait son besoin. */
    @Test
    fun nomsDeNutriment_voisinsNonConfondus() {
        val ref = lireBesoins(
            besoin("DHA", 1.0, unit = "NO"), besoin("AG204", 2.0, unit = "NO"),
            besoin("RETINOL", 3.0, unit = "NO"), besoin("VITA", 4.0, unit = "NO"),
            besoin("VITH", 5.0, unit = "NO"), besoin("VITP", 6.0, unit = "NO")
        )

        val besoins = ref.getRefMapMin().values.associate { it.nutrient.label to it.quantite }
        assertEquals(mapOf("AG226" to 1.0, "AG204" to 2.0, "RETINOL" to 3.0, "VITA" to 4.0), besoins)
        assertEquals(listOf("VITH", "VITP"), ImportUtils.nutrimentsNonReconnus())
    }

    @Test
    fun nutrimentMalOrthographie_nEcrasePasUnAutreNutriment() {
        // Ni par approximation (SODIUMM), ni parce que le nom en contient un autre (CALCIUM_TOTAL)
        val ref = lireBesoins(
            besoin("NA", 0.2), besoin("SODIUMM", 9.0), besoin("CA", 1.0), besoin("CALCIUM_TOTAL", 9.0)
        )

        assertEquals(0.2, ref.obtenirNutriment(NutrientMacro.NA, Reflevel.MIN))
        assertEquals(1.0, ref.obtenirNutriment(NutrientMacro.CAL, Reflevel.MIN))
        assertEquals(listOf("SODIUMM", "CALCIUM_TOTAL"), ImportUtils.nutrimentsNonReconnus())
    }

    @Test
    fun nutrimentInconnu_ignoreEtSignale() {
        ImportUtils.clearResolutionsProblematiques()
        val ref = lireBesoins(besoin("PROTEINE", 45.0), besoin("NUTRIMENT_INEXISTANT", 1.0))

        assertEquals(45.0, ref.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(listOf("NUTRIMENT_INEXISTANT"), ImportUtils.nutrimentsNonReconnus())
    }

    @Test
    fun contenuInvalideOuEtranger_listeVide() {
        assertTrue(lire("").isEmpty())
        assertTrue(lire("{pas du json").isEmpty())
        assertTrue(lire("""[{"UUID": "food-1", "nom": "Aliment", "valMap": {}}]""").isEmpty())
        // Structure reconnue mais sans objet « reference » : aucune référence fabriquée
        val sansReference = """[{"allEquations": [], "allBibliographicReferences": [], "nutrientRequirements": []}]"""
        assertTrue(lire(sansReference).isEmpty())
    }

    /** Référentiel, équations et références enregistrés, puis mis à jour (et non doublés) par un second import. */
    @Test
    fun import_enregistrePuisMetAJour() = runTest {
        val equations = InMemoryEquationRepository()
        val biblios = mutableMapOf<String, BiblioRef>()
        val depotBiblios = object : BiblioRefRepository {
            override suspend fun getBiblioRefById(uuid: String) = biblios[uuid]
            override fun getAllBiblioRefs() = flowOf(biblios.values.toList())
            override suspend fun insertBiblioRef(biblioRef: BiblioRef) = biblios.set(biblioRef.uuid, biblioRef)
            override suspend fun updateBiblioRef(biblioRef: BiblioRef) = biblios.set(biblioRef.uuid, biblioRef)
            override suspend fun deleteBiblioRef(biblioRef: BiblioRef) {
                biblios.remove(biblioRef.uuid)
            }

            override suspend fun clearAllBiblioRefs() = biblios.size.also { biblios.clear() }
        }
        suspend fun importer(nom: String) = ImportUtils.importNutritionalRequirementsFromJson(
            referentiel(equations = listOf(equation("eq-bee", nom, "0")), besoins = listOf(besoin("CA", 1.0))),
            equationRepository = equations, biblioRefRepository = depotBiblios
        )

        importer("BEE chien")
        importer("BEE chien adulte")

        assertEquals(listOf("BEE chien adulte"), equations.getAllEquations().map { it.name })
        assertEquals(setOf("bib-1"), biblios.keys)
    }

    @Test
    fun referenceSansIdentifiant_recoitUnUuidEtUnNomParDefaut() {
        val ref = lire(referentiel(reference = "{}")).single()
        assertTrue(ref.uuid.isNotBlank())
        assertEquals("Référence importée 1", ref.nom)
        assertNull(ref.equationBEE)
    }

    @Test
    fun uniteDeBesoinInconnue_besoinEcarteEtSignale() {
        // « DM », par matière sèche, n'est pas une base de calcul des fichiers V2 : aucune autre ne la remplace
        val ref = lireBesoins(
            besoin("PROTEINE", 18.0, unitRequirement = "DM"),
            besoin("CA", 1.0, unitRequirement = "XYZ"),
            besoin("NA", 0.2)
        )

        assertNull(ref.obtenirNutrimentRef(NutrientMain.PROTEINE, Reflevel.MIN))
        assertNull(ref.obtenirNutrimentRef(NutrientMacro.CAL, Reflevel.MIN))
        assertEquals(0.2, ref.obtenirNutriment(NutrientMacro.NA, Reflevel.MIN))
        assertEquals(
            listOf("PROTEINE (unité de besoin inconnue : DM)", "CA (unité de besoin inconnue : XYZ)"),
            ImportUtils.nutrimentsNonReconnus()
        )
    }

    @Test
    fun uniteDeBesoinNumerique_codesV2() {
        // Numéros V2 : 0 MCAL, 1 KGBW, 2 KGMW, 3 NO, 4 PERC (comme la migration V2)
        val ref = lireBesoins(
            besoin("PROTEINE", 1.0, unitRequirement = "0"),
            besoin("CA", 1.0, unitRequirement = "1"),
            besoin("NA", 1.0, unitRequirement = "2"),
            besoin("K", 1.0, unitRequirement = "3"),
            besoin("P", 1.0, unitRequirement = "4"),
            besoin("MG", 1.0, unitRequirement = "9")
        )

        assertEquals(UnitReqEnum.PERKCAL, ref.unite(NutrientMain.PROTEINE))
        assertEquals(UnitReqEnum.PERKG, ref.unite(NutrientMacro.CAL))
        assertEquals(UnitReqEnum.PERMS, ref.unite(NutrientMacro.NA))
        assertEquals(UnitReqEnum.ABSOLUTE, ref.unite(NutrientMacro.K))
        assertEquals(UnitReqEnum.RATIO, ref.unite(NutrientMacro.PHOS))
        assertNull(ref.obtenirNutrimentRef(NutrientMacro.MG, Reflevel.MIN))
    }

    @Test
    fun nutrimentParNomEnumV2_rapportProteinesPhosphore() {
        // Les fichiers V2 écrivent « PhosphProt » (nom d'énumération, libellé « PROTP ») ; le minimum du potassium
        // reste vide
        val ref = lireBesoins(
            besoin("PhosphProt", 25.0, unit = "NO", unitRequirement = "NO"),
            besoin("K", 1.0, level = "OPTIMIN")
        )

        assertEquals(25.0, ref.obtenirNutriment(NutrientAnalysis.PhosphProt, Reflevel.MIN))
        assertNull(ref.obtenirNutrimentRef(NutrientMacro.K, Reflevel.MIN))
        assertEquals(1.0, ref.obtenirNutriment(NutrientMacro.K, Reflevel.OPTIMIN))
    }

    // Exemple de ration : chien de 30 kg, poids métabolique 30^0,75 = 12,82 kg, BEE 1 600 kcal
    private val poids = 30.0
    private val poidsMetabolique = poids.pow(0.75)
    private val bee = 1600.0

    private val referentielRation by lazy {
        lireBesoins(
            besoin("PROTEINE", 4.95, unitRequirement = "KGMW"), // 63,5 g
            besoin("CA", 0.13, unitRequirement = "KGBW"), // 3,9 g
            besoin("NA", 0.2, unitRequirement = "MCAL"), // 0,32 g
            besoin("K", 2000.0, unit = "MG", unitRequirement = "NO"), // 2 g
            besoin("PhosphProt", 25.0, unit = "NO", unitRequirement = "NO")
        )
    }

    private fun analyser(nutriment: Nutrient, apport: Double, ref: ReferenceEv = referentielRation) =
        calculerConformite(
            valeurNutritionnelle = ValeurNutritionnelle(
                nutriment = nutriment, unite = nutriment.ue, valeur = apport, description = "", complete = true
            ),
            referenceUtilisee = ref,
            besoinEnergetiqueEntretien = bee,
            poidsAnimal = poids,
            poidsMetabolique = poidsMetabolique,
            matiereSecheKg = null
        )?.status

    @Test
    fun exempleRation_besoinsImportesAppliquesALAnalyse() {
        // Protéines par kg de poids métabolique : 70 g couvrent 63,5 g (par kg de poids vif, il en faudrait 148,5)
        assertNull(analyser(NutrientMain.PROTEINE, 70.0))
        assertEquals(ConformiteStatus.CARENCE, analyser(NutrientMain.PROTEINE, 60.0))
        // Calcium par kg de poids vif
        assertNull(analyser(NutrientMacro.CAL, 4.0))
        assertEquals(ConformiteStatus.CARENCE, analyser(NutrientMacro.CAL, 3.5))
        // Sodium pour 1 000 kcal de BEE
        assertNull(analyser(NutrientMacro.NA, 0.35))
        assertEquals(ConformiteStatus.CARENCE, analyser(NutrientMacro.NA, 0.3))
        // Potassium saisi en mg, valeur absolue : 2 g (et non 2 000 g)
        assertNull(analyser(NutrientMacro.K, 2.5))
        assertEquals(ConformiteStatus.CARENCE, analyser(NutrientMacro.K, 1.5))
        // Rapport protéines/phosphore
        assertNull(analyser(NutrientAnalysis.PhosphProt, 28.0))
        assertEquals(ConformiteStatus.CARENCE, analyser(NutrientAnalysis.PhosphProt, 20.0))
    }

    @Test
    fun exempleRation_besoinEnUniteInconnue_neJugePasLaRation() {
        // Un besoin « DM » écarté : la ration n'est ni conforme ni en carence sur ce nutriment
        val ref = lireBesoins(besoin("PROTEINE", 18.0, unitRequirement = "DM"))
        assertNull(analyser(NutrientMain.PROTEINE, 1.0, ref))
        assertNull(analyser(NutrientMain.PROTEINE, 1000.0, ref))
    }
}
