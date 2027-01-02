package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Data.ExamGradeDetail
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.ExplorationEnregistree
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Sync.ChangementRecu
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.InfosServeur
import fr.vetbrain.vetnutri_mp.Sync.PorteeFiche
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Application complète de la version web contre le faux serveur : chaque dépôt commun
 * (`Database*Repository`) sur les tables en ligne lit l'espace, écrit en un seul envoi, et
 * respecte la lecture seule de la base partagée et des fiches de groupe ; une fiche personnelle
 * citée devient une nouvelle version ; « Dupliquer » et « Proposer » passent par l'API.
 */
class ApplicationEnLigneTest {

    private val serveur = FauxServeur()

    private suspend fun page() = serveur.page()

    @BeforeTest
    @AfterTest
    fun nettoyer() = UserErrors.dismiss()

    @Test
    fun consultationAvecRationEnUnSeulEnvoi() = runBlocking {
        serveur.publierAlimentStandard(calcium = 1.5, version = 3)
        val c = page()
        val animal = AnimalEv(nom = "Rex", specieId = "CHIEN")
        c.animaux.saveAnimal(animal)
        val consultation = ConsultationEv(idAnim = animal.uuid, date = LocalDate(2026, 12, 13), weight = 20.0)
        val ration = Ration(idConsult = consultation.uuid, name = "Ration A")
        ration.ajouter("std-1", 250.0)
        consultation.rations += ration

        val avant = serveur.nombreEnvois()
        c.consultations.saveConsultation(consultation)
        assertEquals(avant + 1, serveur.nombreEnvois())
        assertEquals(1, serveur.vivantes("RATIONS").size)
        assertEquals("std-1", serveur.vivantes("ALIMENTS").single().texte("refAlimUnif"))

        // Relue par une autre page : la ration et sa ligne, l'aliment lu dans la base partagée.
        val relue = page().consultation(consultation.uuid)
        val ligne = relue.rations.single().alimentMutableList.single()
        assertEquals(250.0, ligne.quantite)
        assertEquals("Aliment standard", ligne.aliment?.nom)

        // Ligne retirée : seule sa suppression part.
        relue.rations.single().alimentMutableList.clear()
        c.consultations.saveConsultation(relue)
        assertTrue(serveur.vivantes("ALIMENTS").isEmpty())
        assertEquals(1, serveur.vivantes("RATIONS").size)
    }

    @Test
    fun peseeSupprimeeEtMotsClesModifies() = runBlocking {
        val c = page()
        val animal = AnimalEv(nom = "Mina")
        animal.weightHistory += WeightDate(refAnimal = animal.uuid, date = LocalDate(2026, 1, 1), value = 4.0)
        animal.weightHistory += WeightDate(refAnimal = animal.uuid, date = LocalDate(2026, 2, 1), value = 4.2)
        c.animaux.saveAnimal(animal)
        assertEquals(2, serveur.vivantes("WEIGHT").size)

        val fiche = c.animal(animal.uuid)
        fiche.weightHistory.removeAll { it.value == 4.0 }
        c.animaux.saveAnimal(fiche)
        assertEquals(listOf("4.2"), serveur.vivantes("WEIGHT").map { it.texte("value") })
        assertEquals(1, page().animal(animal.uuid).weightHistory.size)

        val motCle = ConsultationKeyword(label = "Obésité")
        c.consultations.saveKeyword(motCle)
        c.consultations.saveKeyword(motCle.copy(label = "Obésité sévère"))
        assertEquals(listOf("Obésité sévère"), serveur.vivantes("CONSULTATION_KEYWORDS").map { it.texte("label") })
        assertEquals(listOf("Obésité sévère"), page().consultations.getAllKeywords().map { it.label })
    }

    @Test
    fun referentielsEquationsBibliographie() = runBlocking {
        val c = page()
        val ref = ReferenceEv(nom = "Référentiel du cabinet", description = "Adulte")
        val id = c.referentiels.saveReferenceEv(ref)
        assertEquals("Référentiel du cabinet", page().referentiels.getReferenceEvById(id)?.nom)
        val relu = c.referentiels.getReferenceEvById(id)!!
        relu.nom = "Référentiel modifié"
        c.referentiels.updateReferenceEv(relu)
        assertEquals("Référentiel modifié", serveur.vivantes("REFERENCE_EV").single().texte("nom"))
        c.referentiels.deleteReferenceEv(id)
        assertTrue(serveur.vivantes("REFERENCE_EV").isEmpty())

        val biblio = BiblioRef(firstAuthor = "Martin", year = 2020, completeRef = "Martin 2020")
        c.bibliographie.insertBiblioRef(biblio)
        assertEquals("Martin", page().bibliographie.getBiblioRefById(biblio.uuid)?.firstAuthor)
        c.bibliographie.updateBiblioRef(biblio.copy(year = 2021))
        assertEquals("2021", serveur.texte("BIBLIO_REFS", biblio.uuid, "year"))

        val equation = Equation(name = "BEE du cabinet", equationScript = "70*BW^0.75", bib = biblio)
        c.equations.saveEquation(equation)
        assertEquals("BEE du cabinet", page().equations.getEquationById(equation.uuid)?.name)
        c.equations.deleteEquation(equation.uuid)
        assertNull(page().equations.getEquationById(equation.uuid))
        c.bibliographie.deleteBiblioRef(biblio.copy(year = 2021))
        assertTrue(serveur.vivantes("BIBLIO_REFS").isEmpty())
    }

    @Test
    fun recettesConseilsNotationExplorations() = runBlocking {
        serveur.publierAlimentStandard(calcium = 1.5, version = 3)
        val c = page()
        val recette = c.recettes.createRecipe("Recette maison", "CHIEN", null)
        val ligne = AlimentRation(uuidUnif = "std-1", refAlimUnif = "std-1", quantite = 50.0)
        c.recettes.addAliments(recette.uuid, listOf(ligne))
        c.recettes.renameRecipe(recette.uuid, "Recette du cabinet")
        val relue = page().recettes.getRecipeById(recette.uuid)!!
        assertEquals("Recette du cabinet", relue.name)
        assertEquals(50.0, relue.alimentMutableList.single().quantite)
        c.recettes.deleteRecipe(recette.uuid)
        assertTrue(serveur.vivantes("RECETTES").isEmpty())

        val conseil = HtmlSection(
            id = "conseil-1", title = "Promenade quotidienne", content = RichTextContent(),
            category = SectionCategory.CONSEIL_HYGIENE
        )
        assertTrue(c.conseils.saveConseil(conseil).isSuccess)
        assertEquals(listOf("Promenade quotidienne"), page().conseils.getConseilsActifs().getOrThrow().map { it.title })
        assertTrue(c.conseils.supprimerConseil("conseil-1").isSuccess)
        assertTrue(serveur.vivantes("HTML_SECTIONS").isEmpty())

        c.notation.saveRule(ExamGradingRuleSet(examId = "exam", exerciseId = "ex1", label = "Barème"))
        val note = ExamGrade("exam", "ex1", "e1", null, "Rex", null, 12.0, null, 12.0, ExamGradeDetail())
        c.notation.saveGrades(listOf(note))
        val autre = page()
        assertEquals("Barème", autre.notation.getRule("exam", "ex1")?.label)
        assertEquals(12.0, autre.notation.getGrades("exam", "ex1").single().finalScore)
        c.notation.clearGrades("exam", "ex1")
        assertTrue(serveur.vivantes("EXAM_GRADES").isEmpty())

        c.explorations.saveExploration(ExplorationEnregistree("x1", "Essai", "CHIEN", "{}", 1L))
        assertEquals("Essai", page().explorations.getExplorationById("x1")?.nom)
        c.explorations.deleteExploration("x1")
        assertTrue(serveur.vivantes("MULTI_RATION_EXPLORATIONS").isEmpty())
    }

    @Test
    fun alimentPersonnelCiteDevientUneNouvelleVersion() = runBlocking {
        val c = page()
        val sync = c.synchronisation()
        c.aliments.insertFood(AlimentEv(uuid = "perso-1", nom = "Pâtée maison"))
        assertEquals("Pâtée maison", page().aliments.getFoodById("perso-1")?.nom)
        assertEquals(PorteeFiche.PERSONNELLE, sync.statutFiche("FOOD", "perso-1")?.portee)

        // Non citée : modifiée en place.
        c.aliments.updateFood(c.aliment("perso-1").copy(brand = "Cuisine"))
        assertEquals("Cuisine", serveur.vivantes("FOOD").single().texte("brand"))

        // Citée par une ration : le serveur refuse la modification en place, une nouvelle version est créée.
        val animal = AnimalEv(nom = "Rex")
        c.animaux.saveAnimal(animal)
        val consultation = ConsultationEv(idAnim = animal.uuid)
        val ration = Ration(idConsult = consultation.uuid, name = "Maison")
        ration.ajouter("perso-1", 300.0)
        consultation.rations += ration
        c.consultations.saveConsultation(consultation)

        c.aliments.updateFood(c.aliment("perso-1").copy(brand = "Cuisine v2"))
        assertTrue(UserErrors.current.value!!.contains("nouvelle version"))
        val statut = sync.statutFiche("FOOD", "perso-1")!!
        assertTrue(statut.depreciee)
        val nouvelle = assertNotNull(statut.remplacePar)
        assertEquals("Cuisine v2", c.aliments.getFoodById(nouvelle)?.brand)
        assertEquals("Cuisine", c.aliments.getFoodById("perso-1")?.brand)
        assertEquals(mapOf("perso-1" to nouvelle), sync.remplacements("FOOD", listOf("perso-1")))
        // La ration cite toujours l'ancienne version.
        assertEquals("perso-1", serveur.vivantes("ALIMENTS").single().texte("refAlimUnif"))
    }

    @Test
    fun ficheDeGroupeEnLectureSeule() = runBlocking {
        val colonnes = buildJsonObject {
            put("uuid", "grp-1")
            put("nameDef", "Aliment du groupe")
            put("version", 2)
        }
        val food = CodecsEnLigne.FOOD.ligne(CodecsEnLigne.FOOD.entite(colonnes))
        val infos = InfosServeur(2, false, null)
        serveur.fichesDeGroupe = listOf(ChangementRecu("FOOD", food, rowVersion = 1, server = infos, access = "read"))
        serveur.empreinteGroupe = "fp-1"
        val c = page()
        val sync = c.synchronisation()
        val fiche = c.aliment("grp-1")
        assertEquals("Aliment du groupe", fiche.nom)
        val statut = sync.statutFiche("FOOD", "grp-1")!!
        assertEquals(PorteeFiche.GROUPE, statut.portee)
        assertTrue(statut.lectureSeule)

        val avant = serveur.nombreEnvois()
        assertFailsWith<SyncException> { c.aliments.updateFood(fiche.copy(brand = "Autre")) }
        assertFailsWith<SyncException> { c.aliments.deleteFood("grp-1") }
        assertEquals(avant, serveur.nombreEnvois())
    }

    @Test
    fun fichePartageeDupliqueeEtProposee() = runBlocking {
        serveur.publierAlimentStandard(calcium = 1.5, version = 3)
        val c = page()
        val sync = c.synchronisation()
        val statut = sync.statutFiche("FOOD", "std-1")!!
        assertEquals(PorteeFiche.PARTAGEE, statut.portee)
        assertEquals(3, statut.version)

        val copie = sync.dupliquer("FOOD", "std-1")
        assertTrue(copie.ok, copie.message)
        val id = assertNotNull(copie.identifiant)
        val personnelle = c.aliment(id)
        assertEquals("Aliment standard", personnelle.nom)
        assertEquals(1.5, personnelle.valMap[NutrientResolver.AllNutrientResolver("Calcium")]?.value)
        assertEquals(PorteeFiche.PERSONNELLE, sync.statutFiche("FOOD", id)?.portee)
        // La copie se modifie.
        c.aliments.updateFood(personnelle.copy(brand = "Ma marque"))
        assertEquals("Ma marque", serveur.texte("FOOD", id, "brand"))

        assertFalse(sync.proposer("FOOD", "std-1", revision = true, justification = " ", source = null).ok)
        val proposition =
            sync.proposer("FOOD", "std-1", revision = true, justification = "Calcium corrigé", source = "Étiquette")
        assertTrue(proposition.ok, proposition.message)
        val envoyee = serveur.propositionsRecues.single()
        assertEquals("revision", envoyee.texte("kind"))
        assertTrue(envoyee["content"].toString().contains("NUTRIENT_VALUES"))
        assertEquals(1, sync.mesPropositions().propositions.size)
        assertTrue(sync.proposer("FOOD", id, revision = false, justification = "Utile à tous", source = null).ok)
    }
}
