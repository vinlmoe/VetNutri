package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BilanEnergetique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAnalysisCalculations
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.VariablesEtape
import fr.vetbrain.vetnutri_mp.Data.convertirPreferencesVersLabelsNutriments
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.View.AnalNut.ContexteBesoins
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Nutriments affichés tant que l'espèce n'en choisit aucun. */
private val NUTRIMENTS_DE_BASE = listOf("PROTEINE", "LIPIDE", "ENA", "CELLULOSE", "CENDRE", "CAL", "PHOS")

/** Nutriments affichés tant que l'animal ou les préférences ne sont pas lus. */
private val NUTRIMENTS_SANS_PREFERENCES = NUTRIMENTS_DE_BASE + listOf(
    "FE", "ZN", "CU", "MN", "I", "SE", "NA", "K", "MG", "CHL",
    "VITA", "VITD", "VITE", "VITB1", "VITB2", "VITB3", "VITB5", "VITB6", "VITB8", "VITB9", "VITB12",
    "O3", "O6", "AG205", "AG226", "EPADHA", "AG60", "AG80", "AG100",
    "LYSINE", "METHIONINE", "TRYPTOPHANE", "CAP", "O6O3", "KNA", "ZNCU", "TAURINE", "CARNITINE"
)

/**
 * Ce que l'onglet Rations affiche, lu une fois dans [AnimalDetailViewModel]. [analysee] : la consultation vue depuis un
 * animal du type de troupeau analysé, sinon la consultation elle-même ; [etape] : la ration choisie si elle est une
 * étape de plan évolutif ; [nutriments] : étiquettes à afficher d'abord ; [groupee] : la ration est une moyenne ou la
 * part d'un animal d'un troupeau, elle ne se modifie pas.
 */
@Immutable
internal data class EtatRations(
    val animal: AnimalEv?,
    val consultation: ConsultationEv?,
    val analysee: ConsultationEv?,
    val ration: Ration?,
    val etape: Ration?,
    val besoins: ContexteBesoins,
    val bilan: BilanEnergetique,
    val nutriments: List<String>,
    val typeAnalyse: String?,
    val groupee: Boolean,
    val lectureSeule: Boolean,
    val examen: Boolean
) {
    /** Troupeau analysé dans son ensemble : ses apports, mais pas les besoins d'un individu. */
    val troupeauEntier: Boolean get() = animal?.estTroupeau == true && typeAnalyse == null

    /** La composition de la ration affichée ne se modifie pas. */
    val rationFigee: Boolean get() = groupee || lectureSeule
}

/** État courant de l'onglet ; relance aussi le calcul de l'énergie additionnelle quand ce qui l'entre change. */
@Composable
internal fun etatRations(
    viewModel: AnimalDetailViewModel,
    examen: Boolean
): EtatRations {
    val animal by viewModel.animal.collectAsState()
    val consultation by viewModel.selectedConsultation.collectAsState()
    val analysee by viewModel.consultationAnalysee.collectAsState()
    val ration by viewModel.selectedRation.collectAsState()
    val portee by viewModel.rationAnalysisScope.collectAsState()
    val typeAnalyse by viewModel.typeTroupeauAnalyse.collectAsState()
    val lectureSeule by viewModel.lectureSeule.collectAsState()
    val reference by viewModel.referenceUtilisee.collectAsState()
    val maladies by viewModel.referencesMaladiesUtilisees.collectAsState()
    val poids by viewModel.poidsEffectif.collectAsState()
    val poidsMetabolique by viewModel.poidsMetabolique.collectAsState()
    val besoinStandard by viewModel.besoinEnergetiqueStandard.collectAsState()
    val besoinApresK by viewModel.besoinEnergetiqueTotal.collectAsState()
    val energieAdditionnelle by viewModel.energieAdditionnelle.collectAsState()
    val preferences by viewModel.preferences.collectAsState()
    val expressionPreferee by viewModel.typeExpressionBesoin.collectAsState()
    val expressionChoisie by viewModel.typeExpressionBesoinOverride.collectAsState()

    // Relancé une fois le besoin de l'étape recalculé ; une équation peut citer le besoin après K
    LaunchedEffect(analysee, maladies, reference, ration, besoinStandard, poidsMetabolique, besoinApresK) {
        viewModel.updateEnergieAdditionnelle(
            referencesMaladies = maladies, consultation = analysee, ration = ration, referenceEv = reference
        )
    }
    val energieApportee by produceState(0.0, ration, reference, preferences, animal) {
        val choisie = ration
        value = if (choisie == null || reference == null || preferences == null || animal == null) 0.0
        else choisie.getDensiteEnergetiqueMoyenne(reference, viewModel.equations) * choisie.getQuantiteTotale()
    }
    val bilan = remember(besoinStandard, energieAdditionnelle, energieApportee, analysee) {
        BilanEnergetique(
            besoinStandard, energieAdditionnelle, energieApportee,
            RationAnalysisCalculations.calculerCoefficientGlobal(analysee)
        )
    }
    return EtatRations(
        animal = animal,
        consultation = consultation,
        analysee = analysee,
        ration = ration,
        etape = remember(consultation, ration?.uuid) {
            consultation?.rations?.firstOrNull { it.uuid == ration?.uuid }?.takeIf(VariablesEtape::estEtape)
        },
        besoins = ContexteBesoins(
            reference = reference,
            poidsAnimal = poids,
            poidsMetabolique = poidsMetabolique,
            besoinStandard = besoinStandard,
            besoinCible = bilan.besoinTotal,
            expression = expressionChoisie ?: expressionPreferee ?: TypeExpressionBesoin.DEFAULT,
            maladies = maladies
        ),
        bilan = bilan,
        nutriments = remember(animal, preferences) { nutrimentsAffiches(animal, preferences) },
        typeAnalyse = typeAnalyse,
        groupee = portee.estGroupe || typeAnalyse != null,
        lectureSeule = lectureSeule,
        examen = examen
    )
}

/** Nutriments à afficher pour l'espèce de l'animal. */
private fun nutrimentsAffiches(animal: AnimalEv?, preferences: PreferencesApplication?): List<String> {
    if (animal == null || preferences == null) return NUTRIMENTS_SANS_PREFERENCES
    return convertirPreferencesVersLabelsNutriments(preferences.getPreferencesEspece(animal.getEspece()))
        .ifEmpty { NUTRIMENTS_DE_BASE }
}

/** Fenêtre de l'onglet Rations, avec ce sur quoi elle porte. */
internal sealed interface FenetreRations {
    data object ValeursMetaboliques : FenetreRations
    data object Coefficients : FenetreRations
    data object CopieDeRation : FenetreRations
    data object Recettes : FenetreRations
    data object Ajustement : FenetreRations
    data class NouvelleRecette(val nom: String) : FenetreRations

    /** [ration] null : à créer. */
    data class Edition(val ration: Ration?) : FenetreRations
    data class Suppression(val ration: Ration) : FenetreRations
    data class NouvelleEtape(val parent: Ration) : FenetreRations
    data class EditionEtape(val etape: Ration) : FenetreRations
    data class Synthese(val parent: Ration) : FenetreRations
    data class AjoutAliment(val ration: Ration) : FenetreRations
    data class DetailNutriment(val valeur: ValeurNutritionnelle, val ration: Ration) : FenetreRations
}

/** Fenêtre ouverte et volet affiché dans l'onglet Rations. */
@Stable
internal class NavigationRations {
    var fenetre by mutableStateOf<FenetreRations?>(null)

    /** Composition de la ration affichée à la place de ses apports. */
    var voletComposition by mutableStateOf(false)

    fun fermer() {
        fenetre = null
    }
}
