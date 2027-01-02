package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.besoinsNonCalcules
import fr.vetbrain.vetnutri_mp.DataBase.AlimentRationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationDao
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationKeywordEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationKeywordLink
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationSummaryRow
import fr.vetbrain.vetnutri_mp.DataBase.EquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.RationEntity
import fr.vetbrain.vetnutri_mp.DataBase.RationSupplementalVariableEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.SupplementalVariableEntity
import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.DatabaseConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.DatabaseReferenceEvRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryAnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate

/** DAO de consultations en mémoire, avec les suppressions en cascade de SQLite. */
private class ConsultationsEnMemoire : ConsultationDao {
    val consultations = linkedMapOf<String, ConsultationEntity>()
    val rations = linkedMapOf<String, RationEntity>()
    val aliments = linkedMapOf<String, AlimentRationEntity>()
    val variables = mutableListOf<SupplementalVariableEntity>()
    val variablesDesRations = mutableListOf<RationSupplementalVariableEntity>()
    var enregistrements = 0

    /** Quelques millisecondes au hasard par écriture : les enregistrements simultanés se chevauchent. */
    @Volatile var latence = false

    /** Écritures refusées (disque plein…). */
    @Volatile var enPanne = false

    private suspend fun attendre() {
        if (latence) delay((0L..15L).random())
    }

    private fun verifierLeDisque() = check(!enPanne) { "disque plein" }

    override suspend fun insert(consultation: ConsultationEntity) {
        consultations[consultation.uuid] = consultation
    }

    override suspend fun update(consultation: ConsultationEntity) {
        verifierLeDisque()
        attendre()
        synchronized(this) {
            consultations[consultation.uuid] = consultation
            enregistrements++
        }
    }

    override suspend fun delete(consultation: ConsultationEntity) {
        verifierLeDisque()
        consultations.remove(consultation.uuid)
        deleteRationsForConsultation(consultation.uuid)
        deleteSupplementalVariablesForConsultation(consultation.uuid)
    }

    override suspend fun insertRation(ration: RationEntity) {
        attendre()
        synchronized(this) { rations[ration.uuid] = ration }
    }

    override suspend fun insertAlimentRation(aliment: AlimentRationEntity) {
        attendre()
        synchronized(this) { aliments[aliment.uuid] = aliment }
    }

    override suspend fun insertSupplementalVariable(supplementalVariable: SupplementalVariableEntity) {
        val (consultation, sorte) = supplementalVariable.let { it.idConsult to it.variableKind }
        variables.removeAll { it.idConsult == consultation && it.variableKind == sorte }
        variables += supplementalVariable
    }

    override suspend fun insertRationSupplementalVariable(supplementalVariable: RationSupplementalVariableEntity) {
        val (ration, sorte) = supplementalVariable.let { it.idRation to it.variableKind }
        require(ration in rations) { "FK RATIONS" }
        variablesDesRations.removeAll { it.idRation == ration && it.variableKind == sorte }
        variablesDesRations += supplementalVariable
    }

    override suspend fun deleteRationsForConsultation(consultationId: String): Unit = synchronized(this) {
        val supprimees = rations.values.filter { it.idConsult == consultationId }.mapTo(HashSet()) { it.uuid }
        rations.keys.removeAll(supprimees)
        aliments.values.removeAll { it.refRation in supprimees }
        variablesDesRations.removeAll { it.idRation in supprimees }
    }

    override suspend fun deleteSupplementalVariablesForConsultation(consultationId: String) {
        variables.removeAll { it.idConsult == consultationId }
    }

    override suspend fun getConsultationById(id: String) = consultations[id]
    override suspend fun getConsultationsForAnimals(animalIds: List<String>) =
        consultations.values.filter { it.idAnim in animalIds }

    override suspend fun getRationsForConsultations(consultationIds: List<String>) =
        synchronized(this) { rations.values.filter { it.idConsult in consultationIds } }

    override suspend fun getAlimentsForRations(rationIds: List<String>) =
        synchronized(this) { aliments.values.filter { it.refRation in rationIds } }

    override suspend fun getSupplementalVariablesForConsultations(consultationIds: List<String>) =
        variables.filter { it.idConsult in consultationIds }

    override suspend fun getSupplementalVariablesForRations(rationIds: List<String>) =
        variablesDesRations.filter { it.idRation in rationIds }

    // Mots-clés : aucun ici
    override suspend fun getAllConsultationKeywords() = emptyList<ConsultationKeywordEntity>()
    override suspend fun getConsultationKeywordByLabel(label: String): ConsultationKeywordEntity? = null
    override suspend fun insertConsultationKeyword(keyword: ConsultationKeywordEntity) = Unit
    override suspend fun getConsultationKeywordLinks() = emptyList<ConsultationKeywordLink>()
    override suspend fun getConsultationSummaries() = emptyList<ConsultationSummaryRow>()
    override suspend fun updateConsultationKeywords(consultationId: String, keywordsJson: String) = Unit
    override suspend fun deleteConsultationKeywords(uuids: List<String>) = Unit
    override suspend fun renameConsultationKeyword(uuid: String, label: String) = Unit
}

/**
 * Plan évolutif et fiche d'un animal, de bout en bout sur le vrai [AnimalDetailViewModel] : étapes, besoins recalculés
 * au poids et aux variables affichés, enregistrement (vrai [DatabaseConsultationRepository]), sélection gardée, lecture
 * seule, troupeau, rafales d'éditions et ordonnance.
 */
class PlanEvolutifInteractionTest : SocleUnSeulFil() {
    private val dao = ConsultationsEnMemoire()
    private val croq = AlimentEv(uuid = "croq", nom = "Croquettes")
    private val huile = AlimentEv(uuid = "huile", nom = "Huile")
    private val rex = AnimalEv(uuid = "a", nom = "Rex")

    private val aliments = faux<FoodRepository> { nom, arguments ->
        val connus = listOf(croq, huile).associateBy { it.uuid }
        when (nom) {
            "getFoodById" -> connus[arguments[0]]
            "getFoodsByUuids" -> (arguments[0] as List<*>).let { cites -> connus.filterKeys { it in cites } }
            else -> null
        }
    }
    private val depot = DatabaseConsultationRepository(dao, aliments)

    private lateinit var vm: AnimalDetailViewModel

    /** Collectes ouvertes avec la fiche, qui durent autant qu'elle. */
    private lateinit var collectes: Set<Job>

    /** Besoin énergétique (kcal/j) du référentiel « Croissance », pour un poids et un poids adulte. */
    private fun bee(poids: Double, adulte: Double) = (254 - 135 * poids / adulte) * poids.pow(0.75)

    /** Un référentiel de croissance (besoin, calcium selon l'activité) et une maladie qui ajoute de l'énergie. */
    private fun referentiels(): DatabaseReferenceEvRepository {
        fun referentiel(id: String, nom: String, maladie: Boolean) =
            ReferenceEvEntity(id, nom, "", maladie, "", "", 1, "CHIEN", "ADULTE", "", "", "", "", "")

        fun equation(id: String, script: String, nature: String = "ENERGYNEED", nutriment: String? = null) =
            EquationEntity(
                uuid = id, name = id, description = "", equationScript = script, specie = "CHIEN", kind = nature,
                consistent = true, bibRef = null, variables = "[]", nutrient = nutriment, ratio = false
            )

        val fiches = listOf(
            referentiel(CROISSANCE, "Croissance", maladie = false), referentiel(EFFORT, "Effort", maladie = true)
        )
        val equations = listOf(
            equation("eqBW", "BW^0.75"), equation("eqBEE", "(254-135*BW/AW)*BW^0.75"),
            equation("eqCalcium", "(0.1 + ACT) * BW", "NEED", "CAL"), equation("eqEffort", "50*D", "ENERCOMP")
        )
        val relations = listOf(
            ReferenceEvEquationEntity(CROISSANCE, "eqBW", "BW"), ReferenceEvEquationEntity(CROISSANCE, "eqBEE", "BEE"),
            ReferenceEvEquationEntity(CROISSANCE, "eqCalcium", "NUT"),
            ReferenceEvEquationEntity(EFFORT, "eqEffort", "NUT")
        )
        return DatabaseReferenceEvRepository(
            faux { nom, arguments ->
                when (nom) {
                    "getReferenceEvById" -> fiches.find { it.uuid == arguments[0] }
                    "getAllReferenceEv" -> fiches
                    "getEquationsForReferences" -> relations.filter { it.referenceEvId in arguments[0] as List<*> }
                    else -> null
                }
            },
            faux { nom, arguments ->
                if (nom == "getEquationsByIds") equations.filter { it.uuid in arguments[0] as List<*> } else null
            },
            faux()
        )
    }

    /** Attend la fin de tout ce que la fiche a lancé, et la mise à jour des états qui en découlent. */
    private suspend fun attendreLaFin() = withTimeout(20_000) {
        fun finie() = vm.viewModelScope.coroutineContext.job.children.all { it in collectes }
        do {
            val calme = finie()
            if (!calme) delay(5)
            laisserFinir()
        } while (!calme || !finie())
    }

    private suspend fun faire(action: () -> Unit) {
        action()
        attendreLaFin()
    }

    /** Fiche de Rex ouverte ; [parallele] : les lectures et écritures sortent du fil commun. */
    private fun surLaFiche(parallele: Boolean = false, essai: suspend () -> Unit) = surUnFil {
        if (parallele) AppDispatchers.setDispatchers(io = Dispatchers.IO, default = fil, main = fil)
        val animaux = InMemoryAnimalRepository()
        animaux.saveAnimal(rex)
        vm = AnimalDetailViewModel(
            depot, animaux, referentiels(), PreferencesRepository(PreferencesStorage()), aliments,
            InMemoryEquationRepository()
        )
        collectes = vm.viewModelScope.coroutineContext.job.children.toSet()
        // Comme l'écran : ces états ne se calculent que s'ils sont lus
        val lectures = listOf(
            vm.poidsEffectif, vm.besoinEnergetiqueStandard, vm.poidsMetabolique, vm.referenceUtilisee,
            vm.besoinEnergetiqueTotal
        ).map { etat -> launch { etat.collect {} } }
        faire { vm.setAnimal(rex) }
        essai()
        lectures.forEach { it.cancel() }
        vm.viewModelScope.coroutineContext.job.cancelAndJoin()
    }

    private fun ligne(uuid: String, aliment: AlimentEv, quantite: Double) =
        AlimentRation(uuid = uuid, refAlimUnif = aliment.uuid, quantite = quantite, aliment = aliment)

    private fun poidsAdulte(kg: Double) = SupplementalvariableP(VariableKind.AdultWeight, kg)

    /** Consultation d'un chien de 5 kg (25 kg adulte), 100 g de croquettes, enregistrée et choisie. */
    private suspend fun consultationEnBase(poidsIdeal: Double? = null): ConsultationEv {
        val c = ConsultationEv(
            uuid = "c", idAnim = "a", weight = 5.0, idealWeight = poidsIdeal, referenceGeneraleId = CROISSANCE,
            suppVarp = mutableListOf(poidsAdulte(25.0)),
            rations = mutableListOf(
                Ration(
                    uuid = "actuelle", idConsult = "c", name = "Actuelle", actual = true,
                    alimentMutableList = mutableListOf(ligne("a1", croq, 100.0))
                )
            )
        )
        depot.saveConsultation(c)
        faire { vm.selectConsultation(c) }
        return c
    }

    private fun consultation() = assertNotNull(vm.selectedConsultation.value)
    private fun ration(uuid: String) = consultation().rations.first { it.uuid == uuid }
    private fun etapes() = consultation().etapesEvolutives.sortedBy { it.poids ?: 0.0 }

    private suspend fun enBase(uuid: String = "c") = assertNotNull(depot.getConsultationById(uuid))
    private suspend fun rationEnBase(uuid: String) = enBase().rations.first { it.uuid == uuid }

    private fun quantites(ration: Ration?): Map<String?, Double> =
        assertNotNull(ration).alimentMutableList.associate { it.refAlimUnif to it.quantite }

    private fun assertProche(attendu: Double, obtenu: Double?, message: String) =
        assertEquals(attendu, assertNotNull(obtenu, message), 1e-6, message)

    /** Le seuil d'une équation de besoin suit le poids et les variables de la consultation, puis de l'étape. */
    @Test
    fun besoinCalcule_suitLaConsultationPuisLEtape() = surLaFiche {
        val c = consultationEnBase()
        fun calcium() = vm.referenceUtilisee.value
            ?.takeIf { it.contientNutriment(NutrientMacro.CAL, Reflevel.OPTIMIN) }
            ?.obtenirNutriment(NutrientMacro.CAL, Reflevel.OPTIMIN)

        fun activite(a: ActivitePhysique) = SupplementalvariableP(VariableKind.Activity, a.valeur)
        suspend fun modifier(poids: Double, a: ActivitePhysique) = faire {
            vm.updateConsultation(c.copy(weight = poids, suppVarp = (c.suppVarp + activite(a)).toMutableList()))
        }

        faire { vm.selectRation(ration("actuelle")) }
        assertEquals(listOf("ACT"), vm.referenceUtilisee.value?.besoinsNonCalcules()?.singleOrNull()?.manquantes)
        assertNull(calcium(), "sans activité, pas de seuil")
        modifier(5.0, ActivitePhysique.MOYENNE)
        assertProche(0.1 * 5.0, calcium(), "entretien")
        modifier(5.0, ActivitePhysique.TRAVAIL_LEGER)
        assertProche(1.1 * 5.0, calcium(), "travail léger")
        modifier(10.0, ActivitePhysique.TRAVAIL_LEGER)
        assertProche(1.1 * 10.0, calcium(), "poids doublé")
        // Étape à 20 kg, travail modéré : son poids et son activité, pas ceux de la consultation
        faire { vm.ajouterEtape(ration("actuelle"), 20.0, listOf(activite(ActivitePhysique.TRAVAIL_MODERE))) }
        faire { vm.selectRation(ration(etapes().last().uuid)) }
        assertProche(2.1 * 20.0, calcium(), "étape du plan")
    }

    /** Énergie complémentaire d'une maladie : elle suit la consultation affichée, fiche en lecture seule comprise. */
    @Test
    fun energieAdditionnelle_suitLaConsultation_etSeCalculeEnLectureSeule() = surLaFiche {
        val c = consultationEnBase()
        val complement = Equation(uuid = "comp", equationScript = "10 * BW", kind = EquationKind.ENERCOMP)
        val maladies = listOf(
            ReferenceEv(uuid = "mal", maladie = true).apply { equationsNut = mutableListOf(complement) }
        )
        fun energie() = vm.energieAdditionnelle.value
        assertNotNull(vm.besoinEnergetiqueTotal.value)
        faire { vm.updateEnergieAdditionnelle(maladies, c, ration("actuelle")) }
        assertEquals(50.0, energie())
        // Même consultation : pas de retour à zéro pendant le nouveau calcul
        vm.updateEnergieAdditionnelle(maladies, c, ration("actuelle"))
        assertEquals(50.0, energie())
        // Plus de ration, puis plus de maladie : le complément précédent ne s'ajoute plus
        vm.updateEnergieAdditionnelle(maladies, c, null)
        assertEquals(0.0, energie())
        faire { vm.updateEnergieAdditionnelle(maladies, c, ration("actuelle")) }
        assertEquals(50.0, energie())
        vm.updateEnergieAdditionnelle(emptyList(), c, ration("actuelle"))
        assertEquals(0.0, energie())

        val avant = dao.enregistrements
        faire { vm.setAnimal(rex, consultationASelectionner = "c", lectureSeule = true) }
        assertNotNull(vm.besoinEnergetiqueTotal.value)
        faire { vm.updateEnergieAdditionnelle(maladies, consultation(), ration("actuelle")) }
        assertEquals("c" to 50.0, consultation().uuid to energie())
        assertEquals(avant, dao.enregistrements, "rien n'est enregistré")
    }

    @Test
    fun lectureSeule_choisirUneAutreConsultation() = surLaFiche {
        consultationEnBase()
        depot.saveConsultation(ConsultationEv(uuid = "c2", idAnim = "a", weight = 7.0))
        // Fiche ouverte en lecture seule (cas reçu, copie d'examen) sur la consultation « c »
        faire { vm.setAnimal(rex, consultationASelectionner = "c", lectureSeule = true) }
        assertEquals("c", consultation().uuid)
        faire { vm.selectConsultation(ConsultationEv(uuid = "c2", idAnim = "a")) }
        assertEquals("c2" to 7.0, consultation().uuid to consultation().weight)
    }

    @Test
    fun quantiteValideeEnQuittantLaRation_vaASaRation() = surLaFiche {
        val c = consultationEnBase()
        val autre = Ration(
            uuid = "autre", idConsult = "c", name = "Autre", alimentMutableList = mutableListOf(ligne("b1", huile, 5.0))
        )
        faire { vm.updateConsultation(c.copy(rations = (c.rations + autre).toMutableList())) }
        assertEquals(2, consultation().rations.size)
        faire { vm.selectRation(autre) }
        // Tapée dans « actuelle », enregistrée après le changement de ration
        faire { vm.updateAlimentQuantity("a1", 350.0, "actuelle") }
        assertEquals(mapOf<String?, Double>("croq" to 350.0), quantites(ration("actuelle")))
        assertEquals(mapOf<String?, Double>("huile" to 5.0), quantites(ration("autre")))
        assertEquals("autre", vm.selectedRation.value?.uuid, "la ration affichée ne change pas")
        assertEquals(mapOf<String?, Double>("croq" to 350.0), quantites(rationEnBase("actuelle")))
    }

    /** « Appliquer la recette » ajoute aux quantités de la ration, dit ce qui manque, et s'annule. */
    @Test
    fun recetteAppliquee_cumuleLAlimentDejaPresentEtDitLesAbsents() = surLaFiche {
        UserErrors.dismiss()
        val c = consultationEnBase()
        faire { vm.selectRation(c.rations.single()) }
        val recette = Ration(
            uuid = "r", idConsult = "", name = "Recette",
            alimentMutableList = mutableListOf(
                AlimentRation(uuid = "r1", refAlimUnif = "croq", quantite = 30.0),
                AlimentRation(uuid = "r2", refAlimUnif = "huile", quantite = 5.0),
                AlimentRation(uuid = "r3", refAlimUnif = "disparu", quantite = 1.0)
            )
        )
        faire { vm.applyRecipeToRation(recette) }
        val cumul = mapOf<String?, Double>("croq" to 130.0, "huile" to 5.0)
        assertEquals(cumul, quantites(ration("actuelle")))
        assertEquals(cumul, quantites(rationEnBase("actuelle")))
        assertEquals(translate("recipe.alimentsAbsents", "1"), UserErrors.current.value)
        val annulation = assertNotNull(vm.annulationRation.value)
        faire { vm.annulerModification(annulation) }
        assertEquals(mapOf<String?, Double>("croq" to 100.0), quantites(ration("actuelle")))
        UserErrors.dismiss()
    }

    @Test
    fun ecritureEnEchec_estDiteALUtilisateur() = surLaFiche {
        val c = consultationEnBase()
        dao.enPanne = true
        val ecritures = listOf<() -> Unit>(
            { vm.deleteConsultation(c) }, { vm.updateConsultation(c.copy(weight = 6.0)) }
        )
        for (ecriture in ecritures) {
            UserErrors.dismiss()
            faire(ecriture)
            assertEquals(translate("commun.enregistrementImpossible", "disque plein"), UserErrors.current.value)
        }
        dao.enPanne = false
        UserErrors.dismiss()
    }

    @Test
    fun ajoutAliment_filtreSurLEspeceDeLAnimal() = surLaFiche {
        fun espece() = vm.addAlimentFilters.value.selectedEspece
        fun mina(espece: Espece) = AnimalEv(uuid = "a", nom = "Mina", specieId = espece.label)
        fun groupe(espece: Espece) = TypeAnimalTroupeau(nom = espece.name, espece = espece.name)
        faire { vm.setAnimal(mina(Espece.CHAT)) }
        assertEquals(Espece.CHAT, espece())
        faire { vm.updateAnimal(mina(Espece.CHIEN)) }
        assertEquals(Espece.CHIEN, espece(), "fiche corrigée")
        val groupes = mutableListOf(groupe(Espece.CHIEN), groupe(Espece.CHAT))
        faire { vm.setAnimal(AnimalEv(uuid = "t", nom = "T", typesTroupeau = groupes)) }
        assertNull(espece(), "troupeau de deux espèces")
    }

    @Test
    fun retourSurLaFiche_animalReluOuAbsent() = surLaFiche {
        consultationEnBase()
        var prets = 0
        var absents = 0
        faire { vm.relireAnimal({ absents++ }, { prets++ }) }
        assertEquals(1 to 0, prets to absents)
        assertEquals("c", consultation().uuid)
        faire { vm.setAnimal(AnimalEv(uuid = "supprimé", nom = "X")) }
        faire { vm.relireAnimal({ absents++ }, { prets++ }) }
        assertEquals(1 to 1, prets to absents)
    }

    @Test
    fun lectureSeule_aucuneEcritureEnBase() = surLaFiche {
        consultationEnBase()
        val avant = dao.enregistrements
        // Copie d'examen ouverte depuis la notation
        faire { vm.setAnimal(rex, consultationASelectionner = "c", lectureSeule = true) }
        assertEquals("c", consultation().uuid)
        assertTrue(vm.lectureSeule.value)
        faire { vm.updateConsultation(consultation().copy(weight = 42.0)) }
        faire { vm.saveFromFullScreen(consultation().copy(weight = 43.0)) }
        faire { vm.duplicateRation(ration("actuelle")) }
        faire { vm.deleteConsultation(consultation()) }
        faire { vm.removeRationFromConsultation(ration("actuelle")) }
        faire { vm.updateRation(ration("actuelle").copy(name = "modifiée")) }
        faire { vm.addRationToConsultation(ration("actuelle").copy(uuid = "nouvelle")) }
        faire { vm.selectRation(ration("actuelle")) }
        faire { ration("actuelle").alimentMutableList.firstOrNull()?.let { vm.removeAlimentFromRation(it.uuid) } }
        assertFalse(vm.deleteAnimal())
        assertEquals(avant, dao.enregistrements, "aucun enregistrement en lecture seule")
        assertEquals(5.0, enBase().weight, "poids inchangé en base")
        assertEquals(1, enBase().rations.size, "aucune ration dupliquée")

        // Un rechargement interne (ex. après partage) garde la lecture seule ; la liste la lève
        faire { vm.setAnimal(rex) }
        assertNotNull(vm.selectedConsultation.value)
        assertTrue(vm.lectureSeule.value)
        faire { vm.setAnimal(rex, lectureSeule = false) }
        assertFalse(vm.lectureSeule.value)
        faire { vm.updateConsultation(consultation().copy(weight = 6.0)) }
        assertEquals(6.0, enBase().weight)
    }

    @Test
    fun selectionConsultation_jamaisPerdueApresEditionAnnulationOuRechargement() = surLaFiche {
        fun c(id: String, mois: Int) = ConsultationEv(
            uuid = id, idAnim = "a", date = LocalDate(2026, mois, 1),
            rations = mutableListOf(Ration(uuid = "r-$id", idConsult = id, name = "Actuelle", actual = true))
        )
        depot.saveConsultation(c("c1", 1))
        depot.saveConsultation(c("c2", 6))
        faire { vm.setAnimal(rex) }
        assertEquals("c2", consultation().uuid, "la plus récente par défaut")

        // Choix de l'utilisateur, puis édition plein écran et enregistrement
        faire { vm.selectConsultation(c("c1", 1)) }
        faire { vm.editConsultationFullScreen(consultation()) }
        faire { vm.saveFromFullScreen(consultation().copy(weight = 7.0)) }
        assertEquals(7.0, dao.consultations["c1"]?.weight)
        assertEquals("c1", consultation().uuid, "sélection conservée après enregistrement")
        assertEquals("r-c1", vm.selectedRation.value?.uuid)

        // Édition depuis le panneau de détail
        faire {
            vm.startEditingConsultation()
            vm.updateConsultation(consultation().copy(weight = 8.0))
            vm.stopEditingConsultation()
        }
        assertEquals(8.0, dao.consultations["c1"]?.weight)
        assertEquals("c1", consultation().uuid, "sélection conservée après mise à jour")

        // Nouveau brouillon annulé : retour sur la consultation d'avant, pas sur le brouillon
        faire { vm.createNewConsultationFullScreen() }
        assertFalse(consultation().uuid in setOf("c1", "c2"))
        faire {
            vm.cancelConsultationEditing()
            vm.closeFullScreenEdit()
        }
        assertEquals("c1", consultation().uuid, "brouillon annulé")

        // Nouveau brouillon enregistré : il devient la sélection
        faire { vm.createNewConsultationFullScreen() }
        val nouvelle = consultation()
        assertFalse(nouvelle.uuid in setOf("c1", "c2"))
        faire { vm.saveFromFullScreen(nouvelle) }
        assertTrue(nouvelle.uuid in dao.consultations)
        assertEquals(nouvelle.uuid, consultation().uuid, "nouvelle consultation sélectionnée")

        // Rechargement du même animal (ex. après partage)
        faire { vm.selectConsultation(c("c1", 1)) }
        faire { vm.setAnimal(rex) }
        assertEquals("c1", consultation().uuid, "sélection conservée au rechargement")
    }

    @Test
    fun rationSansPlan_inchangee() = surLaFiche {
        consultationEnBase(poidsIdeal = 6.0)
        assertEquals("actuelle", vm.selectedRation.value?.uuid)
        assertProche(6.0, vm.poidsEffectif.value, "poids idéal prioritaire hors plan")
        assertProche(bee(6.0, 25.0), vm.besoinEnergetiqueStandard.value, "BEE")
        assertEquals(TypeConsultation.STANDARD, consultation().typeConsultation)
    }

    @Test
    fun planSousUneRation_deBoutEnBout() = surLaFiche {
        consultationEnBase()
        // 1. Première étape ajoutée sous la ration : le plan existe sans changer le type de consultation.
        faire { vm.ajouterEtape(ration("actuelle"), 8.0, emptyList()) }
        val etape = etapes().single()
        assertEquals("actuelle", etape.refRationParente)
        assertEquals(PlanEvolutif.nomAutomatique(8.0, emptyList()), etape.name)
        assertEquals(listOf(100.0), etape.alimentMutableList.map { it.quantite })
        assertEquals(etape.uuid, vm.selectedRation.value?.uuid)
        assertEquals(TypeConsultation.STANDARD, consultation().typeConsultation)
        assertProche(8.0, vm.poidsEffectif.value, "étape 8 kg")
        assertProche(bee(8.0, 25.0), vm.besoinEnergetiqueStandard.value, "BEE 8 kg")

        // 2. Retour sur la ration parente : poids de la consultation
        faire { vm.selectRation(ration("actuelle")) }
        assertProche(5.0, vm.poidsEffectif.value, "ration parente")
        assertProche(bee(5.0, 25.0), vm.besoinEnergetiqueStandard.value, "BEE ration parente")

        // 3. Édition de l'étape : poids + variable ; le nom fixe suit
        faire { vm.selectRation(ration(etape.uuid)) }
        val aw30 = listOf(poidsAdulte(30.0))
        faire { vm.mettreAJourEtape(ration(etape.uuid), 10.0, aw30) }
        assertEquals(PlanEvolutif.nomAutomatique(10.0, aw30), ration(etape.uuid).name)
        assertProche(10.0, vm.poidsEffectif.value, "poids modifié")
        assertProche(bee(10.0, 30.0), vm.besoinEnergetiqueStandard.value, "BEE avec AW de l'étape")

        // 4. Persistance
        val relue = rationEnBase(etape.uuid)
        assertEquals(10.0, relue.poids)
        assertEquals("actuelle", relue.refRationParente)
        assertEquals(aw30, relue.suppVarp)
        assertEquals(TypeConsultation.STANDARD, enBase().typeConsultation)

        // 5. Deuxième étape ; bilans de toutes les rations du plan
        faire { vm.ajouterEtape(ration("actuelle"), 3.0, emptyList()) }
        val legere = etapes().first()
        val plan = PlanEvolutif.planTrie(consultation(), ration("actuelle")).map { it.uuid }
        assertEquals(listOf(legere.uuid, "actuelle", etape.uuid), plan)
        val bilans = vm.bilansEtapes.value
        assertEquals(plan.toSet(), bilans.keys)
        assertProche(bee(10.0, 30.0), bilans[etape.uuid]?.besoinTotal, "bilan 10 kg")
        assertProche(bee(3.0, 25.0), bilans[legere.uuid]?.besoinTotal, "bilan 3 kg")
        assertProche(bee(5.0, 25.0), bilans["actuelle"]?.besoinTotal, "bilan ration parente")

        // 6. Propagation depuis la ration parente
        val avecHuile = ration("actuelle").let {
            it.copy(alimentMutableList = (it.alimentMutableList + ligne("h1", huile, 5.0)).toMutableList())
        }
        faire { vm.updateRationInConsultation(avecHuile) }
        faire { assertEquals(2, vm.propagerAlimentsEtape(ration("actuelle"))) }
        assertEquals(0.0, quantites(rationEnBase(etape.uuid))["huile"])

        // 7. Rafale d'éditions depuis la synthèse, sans attendre
        faire {
            vm.mettreAJourQuantiteEtape(ration(etape.uuid), "croq", 150.0)
            vm.mettreAJourQuantiteEtape(ration(etape.uuid), "huile", 7.0)
            vm.mettreAJourQuantiteEtape(ration("actuelle"), "croq", 90.0)
        }
        assertEquals(mapOf<String?, Double>("croq" to 150.0, "huile" to 7.0), quantites(rationEnBase(etape.uuid)))
        assertEquals(90.0, quantites(rationEnBase("actuelle"))["croq"])

        // 8. Poids d'étape et poids réel ensemble (résumé métabolique) : un seul enregistrement
        faire { vm.selectRation(ration(etape.uuid)) }
        faire { vm.mettreAJourEtape(ration(etape.uuid), 12.0, aw30, poidsReel = 6.0) }
        assertEquals(6.0 to 12.0, enBase().weight to rationEnBase(etape.uuid).poids)
        assertProche(bee(12.0, 30.0), vm.besoinEnergetiqueStandard.value, "BEE après double modification")
        val parente = vm.bilansEtapes.value["actuelle"]?.besoinTotal
        assertProche(bee(6.0, 25.0), parente, "la ration parente suit le poids réel")

        // 9. Groupes d'analyse : les étapes en sont exclues
        fun groupe(portee: RationAnalysisScope) =
            RationAggregator.rationsDuGroupe(consultation(), portee).map { it.uuid }
        assertEquals(listOf("actuelle"), groupe(RationAnalysisScope.GROUPE_ACTUELLES))
        assertEquals(emptyList(), groupe(RationAnalysisScope.GROUPE_PROPOSEES))

        // 10. Suppression d'une étape (variables supprimées en cascade), puis de la ration parente
        faire { vm.removeRationFromConsultation(ration(legere.uuid)) }
        assertEquals(listOf(etape.uuid), enBase().etapesEvolutives.map { it.uuid })
        faire { vm.removeRationFromConsultation(ration("actuelle")) }
        assertTrue(enBase().rations.isEmpty(), "le plan part avec sa ration")
        assertTrue(dao.variablesDesRations.isEmpty())
        assertTrue(vm.bilansEtapes.value.isEmpty())
    }

    /** Quantité, K1 et K2 saisis sans attendre l'enregistrement : chacun part de la fiche affichée, pas de la base. */
    @Test
    fun coefficientsEtQuantiteEnRafale_rienNEstPerdu() = surLaFiche {
        val c = consultationEnBase()
        faire { vm.updateConsultation(c) }
        faire { vm.ajouterEtape(ration("actuelle"), 8.0, emptyList()) }
        faire { vm.selectRation(ration("actuelle")) }
        faire {
            vm.updateAlimentQuantity("a1", 120.0)
            vm.updateCoefficient("c", "k1", 1.5, "Croissance")
            vm.updateCoefficient("c", "k2", 2.0, "Activité")
        }
        assertEquals<Pair<Double?, Double?>>(1.5 to 2.0, enBase().let { it.k1Value to it.k2Value })
        assertEquals(120.0, quantites(rationEnBase("actuelle"))["croq"])
        val bilan = vm.bilansEtapes.value["actuelle"]?.besoinTotal
        assertProche(3.0 * bee(5.0, 25.0), bilan, "le bilan du plan suit K")
    }

    /** Lectures et écritures hors du fil commun, et lentes : l'état final contient toutes les éditions. */
    @Test
    fun rafaleEditions_ioParallele_aucunePerte() = surLaFiche(parallele = true) {
        consultationEnBase()
        faire { vm.ajouterEtape(ration("actuelle"), 8.0, emptyList()) }
        faire { vm.ajouterEtape(ration("actuelle"), 12.0, emptyList()) }
        dao.latence = true
        val attendu = mutableMapOf<String, Double>()
        repeat(6) { tour ->
            for (etape in PlanEvolutif.planTrie(consultation(), ration("actuelle"))) {
                val quantite = 100.0 + tour * 10 + (etape.poids ?: 0.0)
                vm.mettreAJourQuantiteEtape(ration(etape.uuid), "croq", quantite)
                attendu[etape.uuid] = quantite
                yield()
            }
        }
        attendreLaFin()
        dao.latence = false
        fun quantites(c: ConsultationEv) = c.rations.associate { it.uuid to it.alimentMutableList.single().quantite }
        assertEquals(3, attendu.size)
        assertEquals(attendu, quantites(enBase()), "base")
        assertEquals(attendu, quantites(consultation()), "mémoire")
    }

    @Test
    fun ordonnance_rationAvecPlan() = surLaFiche {
        consultationEnBase()
        faire { vm.ajouterEtape(ration("actuelle"), 8.0, emptyList()) }
        val titre = translate(LocalizationKeys.Evolutive.PRESCRIPTION_TITLE)
        suspend fun ordonnance(rations: List<Ration>) = HtmlDocumentBuilder.buildHtml(
            DocumentType.PRESCRIPTION,
            ExportData(
                animal = null, ration = null, reference = null, rations = rations, consultation = consultation()
            )
        )
        assertTrue(titre in ordonnance(consultation().rations))
        assertFalse(titre in ordonnance(consultation().etapesEvolutives))
    }

    @Test
    fun sansDepotsRecettesEtConseils_conseilsVidesEtRecetteRefusee() = surLaFiche {
        consultationEnBase()
        assertEquals(emptyList(), vm.getActiveAdvices().getOrThrow())
        assertFailsWith<IllegalStateException> { vm.saveRationAsRecipe(ration("actuelle"), "Recette") }
    }

    @Test
    fun viewModelStoreVide_lesActionsSuivantesNeModifientPlusLaBase() = surLaFiche {
        consultationEnBase()
        val magasin = ViewModelStore()
        val fabrique = viewModelFactory { initializer { vm } }
        assertSame(vm, ViewModelProvider.create(magasin, fabrique)[AnimalDetailViewModel::class])
        magasin.clear()
        faire { vm.updateRationAliments(ration("actuelle"), emptyList()) }
        assertEquals(mapOf<String?, Double>("croq" to 100.0), quantites(rationEnBase("actuelle")))
    }

    /** Quatre adultes de 20 kg et six jeunes de 5 kg (25 kg adultes), qui se partagent 1 000 g. */
    @Test
    fun troupeau_analyseDuGroupePuisRationParAnimalDUnType() = surLaFiche {
        fun type(id: String, nom: String, nombre: Int, poids: Double) =
            TypeAnimalTroupeau(id = id, nom = nom, nombre = nombre, poids = poids, espece = "CHIEN")

        fun etat(id: String, nombre: Int, poids: Double, variables: Map<String, Double> = emptyMap()) =
            ParametresTypeTroupeau(
                id, nombre = nombre, poids = poids, referenceId = CROISSANCE,
                variables = mapOf("AW" to 25.0) + variables
            )

        fun quantiteAffichee() = quantites(vm.selectedRation.value)["croq"]
        val chenil = AnimalEv(
            uuid = "a", nom = "Chenil",
            typesTroupeau = mutableListOf(type("adultes", "Adultes", 4, 20.0), type("jeunes", "Jeunes", 6, 5.0))
        )
        val jeunes = etat("jeunes", 6, 5.0)
        val c = ConsultationEv(
            uuid = "c", idAnim = "a", parametresTroupeau = mutableListOf(etat("adultes", 4, 20.0), jeunes),
            rations = mutableListOf(
                Ration(
                    uuid = "groupe", idConsult = "c", name = "Chenil", actual = true,
                    alimentMutableList = mutableListOf(ligne("a1", croq, 1000.0))
                )
            )
        )
        depot.saveConsultation(c)
        faire { vm.setAnimal(chenil) }
        faire { vm.chargerReferencesDisponibles() }
        faire { vm.selectConsultation(c) }

        val besoinDuGroupe = 4 * bee(20.0, 25.0) + 6 * bee(5.0, 25.0)
        val analyse = assertNotNull(vm.analyseTroupeau.value, "analyse du groupe calculée")
        assertEquals("groupe" to 10, analyse.rationId to analyse.effectif)
        assertProche(besoinDuGroupe, analyse.besoinGroupe, "besoin du groupe")

        // Un type : la ration affichée est celle d'un adulte, selon sa part du besoin ; elle n'est pas enregistrée
        faire { vm.selectTypeTroupeau("adultes") }
        assertProche(1000.0 * bee(20.0, 25.0) / besoinDuGroupe, quantiteAffichee(), "ration d'un adulte")
        assertProche(20.0, vm.consultationAnalysee.value?.weight, "consultation vue d'un adulte")
        assertProche(1000.0, quantites(ration("groupe"))["croq"], "ration du groupe inchangée")

        faire { vm.selectTypeTroupeau(null) }
        assertProche(1000.0, quantiteAffichee(), "retour à la ration du groupe")

        faire { vm.updateParametresTroupeau(jeunes.copy(nombre = 2)) }
        assertEquals(6, vm.analyseTroupeau.value?.effectif, "effectif modifié")

        // Énergie d'une maladie : dans le besoin du troupeau et dans la part de chaque groupe
        val malade = c.copy(
            referencesMaladies = mutableListOf(EFFORT),
            parametresTroupeau = mutableListOf(
                etat("adultes", 4, 20.0, mapOf("D" to 10.0)), etat("jeunes", 6, 5.0, mapOf("D" to 0.0))
            )
        )
        depot.saveConsultation(malade)
        faire { vm.selectConsultation(malade) }
        val adulte = bee(20.0, 25.0) + 50.0 * 10.0
        val total = 4 * adulte + 6 * bee(5.0, 25.0)
        assertProche(total, vm.analyseTroupeau.value?.besoinGroupe, "besoin avec l'effort")
        faire { vm.selectTypeTroupeau("adultes") }
        assertProche(1000.0 * adulte / total, quantiteAffichee(), "ration d'un adulte avec l'effort")
    }

    private companion object {
        const val CROISSANCE = "ref-croissance"
        const val EFFORT = "ref-effort"
    }
}
