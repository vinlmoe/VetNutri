package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.ConformiteStatus
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ApportRation
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.CalculPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ConstantesChienV2
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PreparateurPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PreparationPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PropositionRation
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ResultatPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.entreesJournal
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.rationCombinee
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.resultatsJournal
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRationSelective
import fr.vetbrain.vetnutri_mp.Data.calculerConformite
import fr.vetbrain.vetnutri_mp.Data.derniereDatee
import fr.vetbrain.vetnutri_mp.Data.elementsDuRapport
import fr.vetbrain.vetnutri_mp.Data.jsonStocke
import fr.vetbrain.vetnutri_mp.Data.matiereSecheKg
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.parMatiereSeche
import fr.vetbrain.vetnutri_mp.Data.texteEnergieNonCalculee
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.CalculPrevisionJournalise
import fr.vetbrain.vetnutri_mp.Repository.PrevisionPoidsRepository
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** État de la prévision affichée. */
sealed class EtatPrevision {
    /** Module désactivé, ou pas encore calculé. */
    data object Inactif : EtatPrevision()
    data object Calcul : EtatPrevision()
    data class Refus(val preparation: PreparationPrevision.Refus) : EtatPrevision()
    data class Resultat(val resultat: ResultatPrevision) : EtatPrevision()
    data class Erreur(val message: String) : EtatPrevision()
}

/**
 * Prévision du poids et besoin apparent du chien adulte (modèle chien-v2) sur la courbe de poids.
 * Les calculs se font hors du fil de l'interface, seulement si le module n'est pas désactivé ;
 * chaque calcul aux entrées nouvelles est enregistré dans le journal local.
 */
class PrevisionPoidsViewModel(
        /** Lecture d'un référentiel par identifiant. */
        private val lireReference: suspend (String) -> ReferenceEv?,
        private val equations: EquationSource?,
        private val depot: PrevisionPoidsRepository,
        dispatcherPrincipal: CoroutineDispatcher = AppDispatchers.Main,
        private val dispatcherCalcul: CoroutineDispatcher = AppDispatchers.Default
) : ViewModel(porteeViewModel(dispatcherPrincipal)) {
    private var calculEnCours: Job? = null

    private val _reglages = MutableStateFlow(ReglagesPrevisionPoids())
    val reglages: StateFlow<ReglagesPrevisionPoids> = _reglages.asStateFlow()

    private val _etat = MutableStateFlow<EtatPrevision>(EtatPrevision.Inactif)
    val etat: StateFlow<EtatPrevision> = _etat.asStateFlow()

    private val _semainesCible = MutableStateFlow(CalculPrevision.SEMAINES_CIBLE_PAR_DEFAUT)
    /** Délai de l'objectif de perte de poids choisi par le clinicien, semaines après la dernière consultation. */
    val semainesCible: StateFlow<Int> = _semainesCible.asStateFlow()

    /** Dernières entrées journalisées par animal : un même calcul n'est pas enregistré deux fois. */
    private val derniersJournaux = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            try {
                _reglages.value = depot.lireReglages()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Réglages illisibles", e)
            }
        }
    }

    /** Applique et enregistre [reglages] ; désactiver le module efface la prévision affichée. */
    fun modifierReglages(reglages: ReglagesPrevisionPoids) {
        _reglages.value = reglages
        if (!reglages.calculer) {
            calculEnCours?.cancel()
            _etat.value = EtatPrevision.Inactif
        }
        viewModelScope.lancerEcriture { depot.enregistrerReglages(reglages) }
    }

    /** Change le délai de l'objectif, dans l'horizon du modèle ; à suivre d'un [calculer]. */
    fun choisirSemainesCible(semaines: Int) {
        _semainesCible.value = semaines.coerceIn(1, ConstantesChienV2.HORIZON_MAX_JOURS / 7)
    }

    /** Recalcule la prévision de [animal] (sans effet si le module est désactivé). */
    fun calculer(animal: AnimalEv) {
        val reglages = _reglages.value
        calculEnCours?.cancel()
        if (!reglages.calculer) {
            _etat.value = EtatPrevision.Inactif
            return
        }
        val semaines = _semainesCible.value
        _etat.value = EtatPrevision.Calcul
        calculEnCours = viewModelScope.launch {
            _etat.value = try {
                calculerPour(animal, reglages, semaines)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Échec du calcul de prévision", e)
                EtatPrevision.Erreur(e.message.orEmpty())
            }
        }
    }

    internal suspend fun calculerPour(
            animal: AnimalEv,
            reglages: ReglagesPrevisionPoids,
            semaines: Int
    ): EtatPrevision {
        val equations = this.equations?.let(::EquationsMemorisees)
        val refs = animal.consultations.associate { c -> c.uuid to referenceGenerale(c) }
        val apports = withContext(dispatcherCalcul) { apportsDesRations(animal.consultations, refs, equations) }
        return when (val preparation = PreparateurPrevision.preparer(animal, refs, apports)) {
            is PreparationPrevision.Refus -> EtatPrevision.Refus(preparation)
            is PreparationPrevision.Pret -> {
                val resultat = withContext(dispatcherCalcul) {
                    val brut = CalculPrevision.calculer(preparation, reglages, semaines)
                    val derniere = animal.consultations.derniereDatee()
                    val rations = derniere?.rations.orEmpty().filter { it.uuid in brut.entrees.rationsFutures }
                    val controlee = brut.proposition?.let {
                        controlerApports(derniere, rations, refs[derniere?.uuid], equations, it)
                    }
                    brut.copy(proposition = controlee)
                }
                journaliser(animal, resultat, semaines, reglages)
                EtatPrevision.Resultat(resultat)
            }
        }
    }

    private suspend fun referenceGenerale(c: ConsultationEv): ReferenceEv? =
            c.referenceGeneraleId?.let { id -> lireOuNull(TAG, "Référentiel $id illisible") { lireReference(id) } }

    /**
     * Énergie (kcal EM/j) et grammes de protéines et de lipides de chaque ration, avec le référentiel de sa
     * consultation. Une teneur inconnue rend le total du nutriment inconnu.
     */
    private suspend fun apportsDesRations(
            consultations: List<ConsultationEv>,
            refs: Map<String, ReferenceEv?>,
            equations: EquationSource?
    ): Map<String, ApportRation> {
        val resultat = mutableMapOf<String, ApportRation>()
        for (c in consultations) {
            val ref = refs[c.uuid]
            for (ration in c.rations) {
                var kcal = 0.0
                var proteines: Double? = 0.0
                var lipides: Double? = 0.0
                for (ligne in ration.alimentMutableList) {
                    if (ligne.aliment == null || ligne.quantite <= 0) continue
                    kcal += ligne.getEnergie(ref, equations)
                    val p = ligne.getNutrientWithComplementary(NutrientMain.PROTEINE, equations, ref)
                    val l = ligne.getNutrientWithComplementary(NutrientMain.LIPIDE, equations, ref)
                    proteines = if (p == null || proteines == null) null else proteines + p * ligne.quantite / 100
                    lipides = if (l == null || lipides == null) null else lipides + l * ligne.quantite / 100
                }
                resultat[ration.uuid] = ApportRation(kcal, proteines, lipides)
            }
        }
        return resultat
    }

    /**
     * Nutriments essentiels (seuils MIN du référentiel) que la ration future, ramenée à l'énergie
     * proposée, ne couvre pas : mêmes contrôles que l'analyse de ration (besoins au poids visé). Besoin
     * d'entretien ou teneur d'un aliment inconnus : pas de contrôle, et la proposition le dit.
     */
    private suspend fun controlerApports(
            consultation: ConsultationEv?,
            rations: List<Ration>,
            reference: ReferenceEv?,
            equations: EquationSource?,
            proposition: PropositionRation
    ): PropositionRation {
        if (consultation == null || reference == null || rations.isEmpty()) return proposition
        val combinee = rationCombinee(rations)
        val kcal = combinee.alimentMutableList.sumOf { it.getEnergie(reference, equations) }
        if (kcal <= 0) return proposition
        val facteur = proposition.kcalParJour / kcal
        // Un aliment à 0 g ne rend pas une teneur inconnue
        val lignes = combinee.alimentMutableList
                .filter { it.quantite > 0.0 }
                .mapTo(mutableListOf()) { it.copy(quantite = it.quantite * facteur) }
        val ration = combinee.copy(alimentMutableList = lignes)
        val nutriments = reference.getRefMapMin().keys.filter { it != NutrientMain.ENERGIE }.distinctBy { it.label }
        if (nutriments.isEmpty()) return proposition
        val elements = nutriments.associate { it.label to elementsDuRapport(it, reference) }
        val valeurs = analyserValeursNutritionnellesRationSelective(
                ration, (nutriments + elements.values.flatten()).map { it.label }.distinct(), equations, reference
        )
        val matiereSeche = ration.matiereSecheKg()
        fun seuilInconnu(n: Nutrient) = matiereSeche == null && reference.parMatiereSeche(n, listOf(Reflevel.MIN))
        fun teneursConnues(n: Nutrient) = !seuilInconnu(n) &&
                elements.getValue(n.label).ifEmpty { listOf(n) }.all { valeurs[it.label]?.complete == true }
        val poids = proposition.poidsCible
        val besoinStandard = CalculMetabolique.besoinEnergetiqueStandard(poids, reference, consultation.suppVarp)
        if (besoinStandard == null) {
            val raison = reference.texteEnergieNonCalculee(poids, consultation.suppVarp)
                    ?: translate("prevision.propose.sansBesoin")
            return proposition.copy(controleImpossible = raison)
        }
        val poidsMetabolique = CalculMetabolique.poidsMetabolique(poids, reference, consultation.suppVarp)
        // Sous le minimum avec un aliment de teneur inconnue : ni carence certaine, ni apport suffisant. Un rapport
        // (Ca/P) dont une teneur manque peut aussi paraître suffisant à tort.
        val (certains, inconnus) = nutriments.filter { n ->
            val conformite = valeurs[n.label]?.let {
                calculerConformite(it, reference, besoinStandard, poids, poidsMetabolique, matiereSeche)
            }
            (conformite?.status == ConformiteStatus.CARENCE && conformite.isCritical) || seuilInconnu(n) ||
                    (elements.getValue(n.label).isNotEmpty() && !teneursConnues(n))
        }.partition(::teneursConnues)
        return proposition.copy(
                carences = certains.map { nomTraduitNutriment(it) },
                controleImpossible = inconnus.takeIf { it.isNotEmpty() }?.let { aRenseigner ->
                    val noms = aRenseigner.joinToString { nomTraduitNutriment(it) }
                    translate("prevision.propose.teneursInconnues", noms)
                }
        )
    }

    /** Écrit le calcul dans le journal local, sauf s'il est identique au dernier de l'animal. */
    private suspend fun journaliser(
            animal: AnimalEv,
            resultat: ResultatPrevision,
            semaines: Int,
            reglages: ReglagesPrevisionPoids
    ) {
        try {
            val entrees = jsonStocke.encodeToString(resultat.entreesJournal(semaines, reglages))
            val resultats = jsonStocke.encodeToString(resultat.resultatsJournal())
            val signature = entrees + resultats
            if (derniersJournaux[animal.uuid] == null) {
                depot.dernierCalcul(animal.uuid)?.let { derniersJournaux[animal.uuid] = it.inputsJson + it.resultsJson }
            }
            if (derniersJournaux[animal.uuid] == signature) return
            depot.journaliser(
                    CalculPrevisionJournalise(
                            uuid = genUUID(),
                            animalUuid = animal.uuid,
                            createdAt = maintenantMs(),
                            modelVersion = ConstantesChienV2.VERSION,
                            moduleState = reglages.etat.name,
                            inputsJson = entrees,
                            resultsJson = resultats
                    )
            )
            derniersJournaux[animal.uuid] = signature
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Calcul non journalisé", e)
        }
    }

    private companion object {
        const val TAG = "PrevisionPoidsViewModel"
    }
}
