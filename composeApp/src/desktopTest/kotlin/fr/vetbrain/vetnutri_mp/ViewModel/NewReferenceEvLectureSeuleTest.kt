package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SaisieConversion
import fr.vetbrain.vetnutri_mp.Data.apercuConversion
import fr.vetbrain.vetnutri_mp.Data.texteConversion
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Un référentiel en lecture seule (base partagée ou groupe) n'est modifié par aucun onglet de l'éditeur, enregistrement
 * silencieux compris ; modifiable, il n'est quitté qu'une fois enregistré.
 */
class NewReferenceEvLectureSeuleTest : SocleUnSeulFil() {
    private val ecritures = mutableListOf<String>()
    private var reponse: () -> Boolean = { true }
    private val reference = ReferenceEv(uuid = "ref-partagee", nom = "Référentiel partagé")

    private val depot = faux<ReferenceEvRepositoryInterface> { nom, _ ->
        when (nom) {
            "getById", "getReferenceEvById" -> reference
            "getAll", "getAllReferenceEv" -> listOf(reference)
            else -> {
                ecritures += nom
                if (nom == "update" || nom == "create") reponse() else null
            }
        }
    }

    private suspend fun editeur() = NewReferenceEvViewModel(depot).also {
        it.initForEdit(reference.uuid)
        laisserFinir()
    }

    @Test
    fun aucuneEcritureEnLectureSeule() = surUnFil {
        val vm = editeur()
        vm.setLectureSeule(true)
        val coefficientsAvant = vm.getCoefficientGroup(0).size

        val equation = Equation(uuid = "eq", equationScript = "BW^0.75")
        vm.updateReference { nom = "Modifié" }
        vm.setEquationBWSilently(equation)
        vm.setEquationBEESilently(equation)
        vm.setEquationDEcomSilently(equation)
        vm.setEquationDErawSilently(equation)
        vm.toggleComplementaryEquation(equation)
        vm.updateCoefficientGroupName(0, "Activité")
        vm.addCoefficient(0, "Sportif", 1.2)
        vm.saveReference()
        vm.saveReferenceSilently()
        laisserFinir()

        assertEquals(emptyList(), ecritures)
        assertEquals("Référentiel partagé", vm.currentReference.value.nom)
        assertNull(vm.currentReference.value.equationBW)
        assertEquals(coefficientsAvant, vm.getCoefficientGroup(0).size)

        // Hors lecture seule, l'enregistrement repasse par le dépôt
        vm.setLectureSeule(false)
        vm.setEquationBWSilently(equation)
        laisserFinir()
        assertTrue(ecritures.isNotEmpty())
    }

    /** La conversion ne touche que la saisie en cours, une seule fois, et note dans la description son hypothèse. */
    @Test
    fun conversionDesSeuils_ignoreeEnLectureSeule_sinonNoteeDansLaDescription() = surUnFil {
        reference.description = "Chien adulte"
        reference.equationBEE = Equation(uuid = "bee", equationScript = "130*BW^0.75")
        reference.definirNutriment(1.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef())
        val vm = editeur()
        val saisie = SaisieConversion(UnitReqEnum.PERKGDM, setOf(UnitReqEnum.PERKCAL), 10.0, 4000.0)
        fun calcium() = vm.currentReference.value.getRefMapMin().getValue(NutrientMacro.CAL)
            .let { it.quantite to it.uniteReq }

        vm.setLectureSeule(true)
        assertFalse(vm.convertirSeuils(saisie))
        assertEquals(1.0 to UnitReqEnum.PERKCAL, calcium())

        vm.setLectureSeule(false)
        assertTrue(vm.convertirSeuils(saisie))
        assertEquals(4.0 to UnitReqEnum.PERKGDM, calcium())
        val apercu = reference.apercuConversion(saisie)
        assertEquals("Chien adulte\n" + texteConversion(saisie, apercu), vm.currentReference.value.description)
        assertFalse(vm.convertirSeuils(saisie), "plus rien à convertir")
        assertEquals(emptyList(), ecritures, "enregistré seulement par « Enregistrer »")
    }

    /** Flèche retour : l'éditeur ne se ferme que si l'enregistrement a eu lieu, sinon la saisie serait perdue. */
    @Test
    fun retourSeulementApresUnEnregistrementReussi() = surUnFil {
        UserErrors.dismiss()
        val vm = editeur()
        var retours = 0

        reponse = { error("disque plein") }
        vm.saveReferenceSilently { retours++ }
        laisserFinir()
        assertEquals(0, retours)
        assertEquals(translate("commun.enregistrementImpossible", "disque plein"), UserErrors.current.value)

        reponse = { false }
        vm.saveReferenceSilently { retours++ }
        laisserFinir()
        assertEquals(0, retours)

        reponse = { true }
        // Second appui pendant l'enregistrement
        repeat(2) { vm.saveReferenceSilently { retours++ } }
        laisserFinir()
        assertEquals(1, retours)

        ecritures.clear()
        vm.updateReference { nom = "" }
        vm.saveReferenceSilently { retours++ }
        laisserFinir()
        assertEquals(1, retours, "sans nom, rien n'est enregistré : l'écran demande quoi faire")
        assertTrue(ecritures.isEmpty())
        UserErrors.dismiss()
    }
}
