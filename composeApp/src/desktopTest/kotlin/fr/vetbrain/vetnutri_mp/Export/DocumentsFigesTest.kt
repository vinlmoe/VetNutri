package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite
import fr.vetbrain.vetnutri_mp.Data.avecBesoinsCalcules
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.fail
import kotlinx.coroutines.runBlocking

/**
 * Documents figés à l'octet près : un blanc déplacé ou une case perdue dans le HTML ne se voit dans aucun autre test.
 * Après un changement voulu, recopier dans `desktopTest/resources/documents` le fichier écrit dans `build/documents`.
 */
class DocumentsFigesTest {
    private val clinique =
        CliniqueInfo("Clinique <des> Tilleuls", "", "69000", "Lyon", "0400000000", "", "data:image/png;base64,AAAA")
    private val praticien =
        PractitionerInfo("Dr O'Petit", "12345", "1 rue & Cie", "26000", "Valence", "0600000000", "a@b.fr")

    private fun aliment(uuid: String, marque: String?, nom: String?, unite: ContEnum, masse: Double, facteur: Double) =
        AlimentEv(uuid = uuid, brand = marque, gamme = "null", nom = nom, cont = unite, quantInt = masse).apply {
            val teneurs: Map<Nutrient, Double> = mapOf(
                NutrientMain.ENERGIE to 350.0, NutrientMain.HUMIDITE to 8.0, NutrientMain.PROTEINE to 25.0,
                NutrientMain.LIPIDE to 12.0, NutrientMain.ENA to 40.0, NutrientMain.CENDRE to 7.0,
                NutrientMain.CELLULOSE to 3.0, NutrientMacro.CAL to 1.2, NutrientMacro.PHOS to 0.9,
                NutrientMacro.NA to 0.3, NutrientMacro.K to 0.7, NutrientMin.ZN to 12.0, NutrientMin.CU to 1.5,
                NutrientVitam.entries.first() to 900.0, NutrientLipid.O3 to 0.4, NutrientLipid.O6 to 2.0,
                AAEnum.ARGININE to 1.1, NutrientOther.TAURINE to 0.1,
                CustomNutrient("Bêta-glucane", "PERSO1", "g") to 0.5
            )
            teneurs.forEach { (nutriment, valeur) -> setNutrient(nutriment, valeur * facteur) }
        }

    private val aliments = listOf(
        aliment("a1", "\"Marque\"", "Croquettes <adulte> & chiot", ContEnum.SACHET, 60.0, 1.0),
        aliment("a2", null, "'Pâtée'", ContEnum.CAN, 85.5, 0.3),
        aliment("a3", null, "Huile de colza", ContEnum.ML, 0.92, 0.1),
        aliment("a4", null, null, ContEnum.NO, 10.0, 0.5)
    )

    private fun ration(
        uuid: String,
        nom: String,
        facteur: Double = 1.0,
        parent: String? = null,
        poids: Double? = null
    ) = Ration(
        uuid = uuid, idConsult = "c", name = nom,
        etapeEvolutive = parent != null, refRationParente = parent, poids = poids,
        alimentMutableList = aliments.mapIndexed { i, a ->
            AlimentRation(uuid = "$uuid$i", refAlimUnif = a.uuid, quantite = 123.45 * facteur / (i + 1), aliment = a)
        }.toMutableList()
    )

    /** Seuils de toutes les formes de repère, et un besoin que l'animal ne permet pas de calculer. */
    private val reference = ReferenceEv(uuid = "ref", nom = "Référentiel « test »", espece = Espece.CHIEN).apply {
        equationBW = Equation(uuid = "bw", equationScript = "BW ^ 0.75")
        equationBEE = Equation(uuid = "bee", equationScript = "100 * BW ^ 0.75")
        equationsNut = mutableListOf(
            Equation(
                uuid = "e", name = "Besoin < x", equationScript = "ACT * BW",
                kind = EquationKind.NEED, nutrient = NutrientMacro.K
            )
        )
        fun seuils(nutriment: Nutrient, vararg niveaux: Pair<Reflevel, Double>) = niveaux.forEach { (niveau, valeur) ->
            definirNutriment(valeur, nutriment, niveau, UnitReqEnum.PERKCAL, BiblioRef())
        }
        seuils(
            NutrientMain.PROTEINE,
            Reflevel.MIN to 45.0, Reflevel.OPTIMIN to 60.0, Reflevel.OPTIMAX to 90.0, Reflevel.MAX to 120.0
        )
        seuils(NutrientMacro.CAL, Reflevel.MIN to 1.0, Reflevel.MAX to 4.5)
        seuils(NutrientMacro.PHOS, Reflevel.OPTIMIN to 3.0)
        seuils(NutrientMin.ZN, Reflevel.OPTIMAX to 20.0)
    }.avecBesoinsCalcules(16.0, 8.0, 800.0, emptyList())

    private val conseil = HtmlSection(
        id = "s'1", title = "Conseil", category = SectionCategory.CONSEILS, tags = listOf("eau"),
        content = RichTextContent(
            listOf(
                TextBlock.Paragraph("p1", "Deux\nlignes & plus", TextFormatting(true, true, true, true, 14, "#FF0000")),
                TextBlock.Paragraph("p2", "Taille seule", TextFormatting(fontSize = 9)),
                TextBlock.Paragraph("p3", "Couleur refusée", TextFormatting(color = "url(x)")),
                TextBlock.Heading("h", 9, "Titre"),
                TextBlock.ListBlock("l1", listOf("un", "deux")),
                TextBlock.ListBlock("l2", listOf("un"), isOrdered = true),
                TextBlock.TableBlock("t", listOf("A", "B"), listOf(listOf("1", "2"), listOf("3", "<4>"))),
                TextBlock.RawHtml(
                    "r", "<p onclick='x()' style='color: red; position: fixed'>Brut</p><script>x()</script>"
                )
            )
        )
    )

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @AfterTest
    fun nettoyer() {
        IdentiteDocuments.courante = null
        LocalizationManager.initialize("fr")
    }

    private fun verifier(fichier: String, produit: String) {
        if (javaClass.getResource("/documents/$fichier")?.readText() == produit) return
        val sortie = File("build/documents/$fichier").apply { parentFile.mkdirs() }
        sortie.writeText(produit)
        fail("$fichier a changé : comparer avec ${sortie.absolutePath}")
    }

    @Test
    fun compteRendu() = runBlocking {
        val donnees = ExportData(
            animal = AnimalEv(uuid = "animal", nom = "Rex & Co", id = "250<1>"), ration = ration("r", "Ration"),
            reference = reference, title = "Bilan de \"Rex\"", additionalText = "À revoir\ndans 3 mois",
            htmlSections = listOf(conseil), clinique = clinique.copy(adressePostale = "12 avenue"),
            typeExpressionBesoin = TypeExpressionBesoin.PAR_KCAL, poidsAnimal = 16.0, poidsMetabolique = 8.0,
            besoinEnergetiqueStandard = 800.0, besoinEnergetiqueTotal = 880.0, energieApportee = 650.0,
            energieAdditionnelle = 80.0, kCalcule = 1.1, kObserve = 0.95, pourcentageCouverture = 74.0,
            equations = InMemoryEquationRepository(),
            referencesMaladies = listOf(reference, reference.copy(uuid = "m"))
        )
        verifier("compte-rendu.html", HtmlDocumentBuilder.buildHtml(DocumentType.RATION_ANALYSIS, donnees))
        val sansEquations = donnees.copy(
            clinique = null, htmlSections = emptyList(), equations = null, typeExpressionBesoin = null,
            pourcentageCouverture = 104.0, kObserve = 1.3, ration = ration("r", "Ration", facteur = 0.0)
        )
        val html = HtmlDocumentBuilder.buildHtml(DocumentType.RATION_ANALYSIS, sansEquations)
        verifier("compte-rendu-ration-vide.html", html)
    }

    @Test
    fun compteRenduSansDonneesDansLEspaceOuvert() = runBlocking {
        LocalizationManager.initialize("en")
        IdentiteDocuments.courante = clinique.copy(logoDataUri = "https://exemple.fr/logo.png", email = "c@d.fr")
        val sansDonnees = ExportData(null, null, null, isLandscape = true)
        verifier("compte-rendu-vide.html", HtmlDocumentBuilder.buildHtml(DocumentType.RATION_ANALYSIS, sansDonnees))
    }

    @Test
    fun ordonnance() = runBlocking {
        val etapes = (1..5).map { ration("e$it", "Étape $it", 0.2 * it, parent = "p", poids = 3.0 * it) }
        val rations = listOf(ration("p", "Croissance"), ration("std", "Ménagère")) + etapes
        val donnees = ExportData(
            animal = AnimalEv(uuid = "animal", nom = "Rex", id = "250"), ration = null, reference = reference,
            conseils = listOf("Peser <souvent>", "Eau"), additionalText = "Note",
            htmlSections = listOf(conseil, conseil), rations = rations, practitioner = praticien,
            clinique = clinique, equations = InMemoryEquationRepository(),
            consultation = ConsultationEv(uuid = "c", weight = 7.0, rations = rations.toMutableList())
        )
        verifier("ordonnance.html", HtmlDocumentBuilder.buildHtml(DocumentType.PRESCRIPTION, donnees))
        val simple =
            ExportData(null, null, null, title = "Rx", practitioner = praticien, rations = listOf(ration("std", "")))
        LocalizationManager.initialize("en")
        verifier("ordonnance-simple.html", HtmlDocumentBuilder.buildHtml(DocumentType.PRESCRIPTION, simple))
    }

    @Test
    fun ficheAliment() = runBlocking {
        val fiche = FicheAliment(
            "Pâtée <maison>",
            listOf(
                SectionFiche(
                    "Procédé", "Voir https://exemple.fr/a?b=1&c=2 et doi:10.1000/xyz123.\nFin",
                    remarque = "Relu & validé"
                ),
                SectionFiche(
                    "Valeurs", entetes = listOf("Nutriment", "g", "%"),
                    lignes = List(16) { listOf("N$it", "$it", "<$it>") }
                )
            )
        )
        val donnees = ExportData(null, null, null, title = "Fiche", fiche = fiche, clinique = clinique)
        verifier("fiche.html", HtmlDocumentBuilder.buildHtml(DocumentType.FICHE_ALIMENT, donnees))
    }

    private val graphiques =
        listOf(GraphiqueExporte("images/a.jpg", "Densité_1"), GraphiqueExporte("images/b.jpg", "Part de 50 %"))

    @Test
    fun graphiquesDesRations() {
        val libelles = LibellesExport(
            graphiques = "Graphiques", rations = "Rations", aliment = "Aliment", marque = "Marque",
            quantite = "Quantité (g/j)", part = "Part (%)", total = "Total",
            rationActuelle = "actuelle", rationProposee = "proposée",
            consultation = "Consultation", virguleDecimale = true, langueLatex = "french"
        )
        val doc = DocumentGraphiques(
            "Filou & Cie", "2026-10-31", graphiques,
            listOf(
                RationExportee(
                    "1", "Ration #1", "31/10/2026", actuelle = true,
                    aliments = listOf(
                        AlimentExporte("Riz | cuit", "Marque_A", 150.25), AlimentExporte("Œuf\n~", "", 50.0)
                    )
                ),
                RationExportee("Σ", "Σ rations", "31/10/2026", actuelle = false, aliments = emptyList())
            )
        )
        verifier("rations.md", DocumentGraphiquesRations.markdown(doc, libelles))
        verifier("rations.tex", DocumentGraphiquesRations.latex(doc, libelles))
        val sansGraphique = doc.copy(sousTitre = "", graphiques = emptyList())
        val anglais = libelles.copy(virguleDecimale = false, langueLatex = "english")
        verifier("rations-sans-graphique.md", DocumentGraphiquesRations.markdown(sansGraphique, anglais))
        verifier("rations-sans-graphique.tex", DocumentGraphiquesRations.latex(sansGraphique, anglais))
    }

    @Test
    fun graphiquesDesAliments() {
        val libelles = LibellesExportAliments(
            graphiques = "Graphiques", elements = "Aliments et rations", numero = "N°", detail = "Marque ou type",
            statistiques = LibellesStatistiques(
                statistiques = "Statistiques", mesure = "Mesure", groupe = "Groupe",
                moyenne = "Moyenne", ecartType = "Écart-type", minimum = "Minimum", mediane = "Médiane",
                maximum = "Maximum", aliments = "Aliments", aliment = "Aliment", marque = "Marque",
                virguleDecimale = true, langueLatex = "french"
            )
        )
        val boite = StatistiquesBoite(5, 1.234, 12.34, 123.4, 0.5, 200.0, listOf(1500.0), 98.76, 45.6)
        val doc = DocumentAliments(
            "Aliments {A}", "Sous-titre", graphiques,
            listOf(ElementGraphiqueExporte("1", "Riz | cuit", "Marque_A"), ElementGraphiqueExporte("Σ", "Somme", "")),
            listOf(
                TableauExporte(
                    "Heatmap", "Note à 5 %", listOf("Aliment") + List(9) { "C$it" },
                    listOf(List(10) { "v$it" }, listOf("Riz", "-"))
                ),
                TableauExporte("Sans note", "", listOf("Seule"), listOf(listOf("x")))
            ),
            ComparaisonExportee(
                listOf(MesureStatistiques("Densité", boite, null)),
                GroupeExporte("A & a", listOf("Riz" to "M|1")), GroupeExporte("B", emptyList())
            )
        )
        verifier("aliments.md", DocumentGraphiquesAliments.markdown(doc, libelles))
        verifier("aliments.tex", DocumentGraphiquesAliments.latex(doc, libelles))
        val vide = DocumentAliments("Titre", "", emptyList(), emptyList(), comparaison = null)
        verifier("aliments-vide.md", DocumentGraphiquesAliments.markdown(vide, libelles))
        verifier("aliments-vide.tex", DocumentGraphiquesAliments.latex(vide, libelles))
    }
}
