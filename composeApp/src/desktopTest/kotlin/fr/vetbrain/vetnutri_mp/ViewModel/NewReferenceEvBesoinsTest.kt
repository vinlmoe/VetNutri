package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.attendre
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf

/** Équations « Besoin nutritionnel » d'un référentiel : proposées, associées, et modifiables depuis leur éditeur. */
class NewReferenceEvBesoinsTest : SocleUnSeulFil() {

    private fun equation(id: String, espece: Espece?, nature: EquationKind = EquationKind.NEED) = Equation(
        uuid = id, name = id, equationScript = "BW", specie = espece, kind = nature, nutrient = NutrientMacro.CAL
    )

    private val chat = equation("chat", Espece.CHAT)
    private val chien = equation("chien", Espece.CHIEN)

    /** Référentiel en base, déjà associé à l'équation du chat. */
    private var enregistree = ReferenceEv(uuid = "ref", nom = "Chien", espece = Espece.CHIEN)
        .apply { equationsNut = mutableListOf(chat) }

    private val references = faux<ReferenceEvRepositoryInterface> { nom, arguments ->
        when (nom) {
            "getById", "getReferenceEvById" -> enregistree.deepCopy()
            "getAll", "getAllReferenceEv" -> listOf(enregistree)
            "update" -> true.also { enregistree = arguments[0] as ReferenceEv }
            else -> null
        }
    }

    private fun associees(reference: ReferenceEv) = reference.equationsNut.map { it.uuid }

    @Test
    fun besoinsDeLEspeceEtDejaAssocies_seProposentEtSAssocient() = surUnFil {
        val livrees = listOf(
            chat, chien, equation("energie", Espece.CHIEN, EquationKind.ENERGYNEED), equation("lapin", Espece.LAPIN),
            equation("maximum", Espece.CHIEN, EquationKind.NEEDMAX)
        )
        val vm = NewReferenceEvViewModel(references, faux<EquationRepository> { _, _ -> livrees })
        vm.initForEdit("ref")
        vm.loadEquations()
        laisserFinir()
        // Celle du chat, déjà associée, reste visible pour pouvoir être retirée
        assertEquals(setOf("chien", "chat", "maximum"), vm.getNeedEquationsForCurrent().map { it.uuid }.toSet())
        assertEquals(emptyList(), vm.getComplementaryEquationsForCurrent())

        vm.toggleComplementaryEquation(chien)
        laisserFinir()
        assertEquals(listOf("chat", "chien"), associees(enregistree))
        vm.toggleComplementaryEquation(chat)
        laisserFinir()
        assertEquals(listOf("chien"), associees(vm.currentReference.value))
        assertEquals(listOf("chien", "maximum"), vm.getNeedEquationsForCurrent().map { it.uuid })
    }

    /** L'énergie d'un besoin complémentaire se remplace en une écriture, sans toucher aux autres équations. */
    @Test
    fun energieDuBesoinComplementaire_seRemplace() = surUnFil {
        val ancienne = equation("ancienne", Espece.CHIEN, EquationKind.ENERCOMP)
        val nouvelle = equation("nouvelle", Espece.CH, EquationKind.ENERCOMP)
        enregistree.equationsNut = mutableListOf(chat, ancienne)
        val equations = faux<EquationRepository> { _, _ -> listOf(chat, ancienne, nouvelle) }
        val vm = NewReferenceEvViewModel(references, equations)
        vm.initForEdit("ref")
        vm.loadEquations()
        laisserFinir()
        assertEquals(listOf("ancienne", "nouvelle"), vm.getEnergyComplementsForCurrent().map { it.uuid })
        vm.setEnergyComplement(nouvelle)
        laisserFinir()
        assertEquals(listOf("chat", "nouvelle"), enregistree.equationsNut.map { it.uuid })
        vm.setEnergyComplement(null)
        laisserFinir()
        assertEquals(listOf("chat"), enregistree.equationsNut.map { it.uuid })
    }

    /** Associer une équation depuis son éditeur enregistre une copie du référentiel : ses coefficients K y restent. */
    @Test
    fun associerUneEquation_gardeLesCoefficientsK() = surUnFil {
        enregistree.nomk1 = "Race"
        enregistree.modk1 = mutableListOf(CoefP(description = "Nordique", coef = 0.8, groupUUID = 0))
        val avant = enregistree
        val vm = EquationViewModel(faux { _, _ -> listOf(chat, chien) }, faux(), references)
        vm.toggleEquationForReference(chien, enregistree)
        // `EquationViewModel` passe aussi par le fil graphique : attendre l'état voulu
        attendre { enregistree !== avant }
        assertEquals(listOf("chat", "chien"), associees(enregistree))
        val coefficients = enregistree.modk1.map { it.description to it.coef }
        assertEquals("Race" to listOf("Nordique" to 0.8), enregistree.nomk1 to coefficients)
    }

    /** Aucune équation livrée n'a de description : elle n'est pas demandée pour les modifier. */
    @Test
    fun equationSansDescription_seModifie() = surUnFil {
        var ecrite: Equation? = null
        val fiche = BiblioRef(uuid = "biblio", completeRef = "Référence")
        val livree = equation("part", Espece.CH, EquationKind.COMPLEMENTARY_NUTRIENT).copy(bib = fiche)
        val equations = faux<EquationRepository> { nom, arguments ->
            when (nom) {
                "getAllEquations" -> listOf(livree)
                "getEquationById" -> livree
                "saveEquation" -> Unit.also { ecrite = arguments[0] as Equation }
                else -> null
            }
        }
        val vm = EquationViewModel(equations, faux { _, _ -> flowOf(listOf(fiche)) }, faux())
        vm.loadEquation("part")
        attendre { vm.currentEquation.value.uuid == "part" }
        assertEquals("", vm.currentEquation.value.description)
        vm.updateEquationScript("90*FOURRAGEDM/DM")
        assertTrue(vm.saveCurrentEquation(), vm.operationMessage.value)
        attendre { ecrite != null }
        assertEquals("90*FOURRAGEDM/DM", ecrite?.equationScript)

        // Un seuil et un nutriment complété demandent leur nutriment dans l'éditeur, pas une équation d'énergie
        assertEquals(
            setOf(EquationKind.NEED, EquationKind.NEEDMAX, EquationKind.COMPLEMENTARY_NUTRIENT),
            EquationKind.entries.filter { vm.updateKind(it); vm.isNutrientRequired() }.toSet()
        )
    }
}
