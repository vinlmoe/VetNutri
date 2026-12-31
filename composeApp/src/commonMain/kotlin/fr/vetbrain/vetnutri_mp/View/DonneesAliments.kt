package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv

/** Réglages de l'écran d'analyse des aliments. */
@Stable
internal class ReglagesAliments {
    var onglet by mutableStateOf(OngletAliments.DENSITE)
    var enMatiereSeche by mutableStateOf(false)
    var nutrimentX by mutableStateOf(optionNutriment("proteine"))
    var nutrimentY by mutableStateOf(optionNutriment(""))
    val nutriments: List<NutrimentOption> get() = listOf(nutrimentX, nutrimentY)

    /** Aliment ou ration choisi, et ceux qui sont retirés des graphiques. */
    var selection by mutableStateOf<String?>(null)
    var masques by mutableStateOf(emptySet<String>())

    /** Carte des besoins : seuils minimums seulement, et multiplicateur des apports. */
    var auMinimum by mutableStateOf(false)
    var coefficient by mutableStateOf(1.0)

    /** Nutriments ajoutés aux boîtes à moustaches ([NutrimentOption.key]). */
    var nutrimentsBoites by mutableStateOf(emptyList<String>())
}

/** Ce que l'écran mesure, et par quoi. */
internal class SourcesAliments(
    val aliments: List<AlimentEv>,
    /** Aliments comparés aux premiers ; vide : pas de comparaison. */
    val groupeB: List<AlimentEv>,
    /** Noms donnés aux groupes, vides pour « Groupe A » et « Groupe B ». */
    val nomA: String,
    val nomB: String,
    /** Consultation dont les rations se placent parmi les aliments. */
    val consultation: ConsultationEv?,
    val entretien: EntretienAnimal,
    val reference: ReferenceEv?,
    val equations: EquationSource
)

/** Valeurs affichées par l'écran d'analyse des aliments. */
internal class DonneesAliments(
    val aliments: List<AlimentAnalyseData>,
    val rations: List<AlimentAnalyseData>,
    val groupeB: List<AlimentAnalyseData>,
    val noms: NomsDesGroupes,
    /** Aliments, sans ceux que l'utilisateur a masqués. */
    val visibles: List<AlimentAnalyseData>,
    /** Aliments et rations placés sur les graphiques. */
    val representes: List<AlimentAnalyseData>,
    val boites: List<MesureBoites>,
    val nutrimentsAjoutables: List<NutrimentOption>,
    /** Aliments à mesurer de nouveau. */
    val enAttente: Boolean,
    /** Un calcul au moins n'est pas terminé. */
    val enCours: Boolean
)

/** Dernier résultat d'un calcul, remplacé quand le suivant n'est plus [enCours]. */
private class Calcul<T>(val valeur: T, val enCours: Boolean)

/** Résultat de [calcul], refait quand une des [cles] change ; [initial] avant le premier. */
@Composable
private fun <T> calculer(initial: T, vararg cles: Any?, calcul: suspend () -> T): Calcul<T> {
    var resultat by remember { mutableStateOf(initial) }
    var fini by remember(*cles) { mutableStateOf(false) }
    LaunchedEffect(*cles) {
        resultat = calcul()
        fini = true
    }
    return Calcul(resultat, !fini)
}

/** Mesure les [sources] hors du fil de l'interface, selon la base et les nutriments des [reglages]. */
@Composable
internal fun mesurerAliments(sources: SourcesAliments, reglages: ReglagesAliments): DonneesAliments {
    val seche = reglages.enMatiereSeche
    val masques = reglages.masques
    val ajoutes = reglages.nutrimentsBoites
    val aliments = sources.aliments
    val groupeB = sources.groupeB
    val consultation = sources.consultation
    val reference = sources.reference
    val equations = sources.equations

    val aucun = emptyList<AlimentAnalyseData>()
    val analyses = calculer(aucun, aliments, reference, equations, seche) {
        analyserAliments(aliments, reference, equations, seche)
    }
    val analysesB = calculer(aucun, groupeB, reference, equations, seche) {
        analyserAliments(groupeB, reference, equations, seche)
    }
    val calculRations = calculer(aucun, consultation, reference, equations, seche) {
        consultation?.let { rationsParmiLesAliments(it, reference, equations, seche) }.orEmpty()
    }
    // Les rations d'une autre base ou d'une autre consultation ne se placent pas parmi ces aliments
    val rations = if (calculRations.enCours) aucun else calculRations.valeur
    val visibles = remember(analyses.valeur, masques) { analyses.valeur.filter { it.aliment.uuid !in masques } }

    val valeursBoites = calculer(
        emptyMap<String, ValeursGroupes>(), ajoutes, visibles, groupeB, analysesB.valeur, reference, equations, seche
    ) {
        if (groupeB.isEmpty()) emptyMap()
        else valeursNutrimentsGroupes(
            (ajoutes + CLE_ENA).distinct(), visibles, analysesB.valeur, reference, equations, seche
        )
    }
    return DonneesAliments(
        aliments = analyses.valeur,
        rations = rations,
        groupeB = analysesB.valeur,
        noms = NomsDesGroupes(
            libelleGroupe("A", sources.nomA, visibles.size), libelleGroupe("B", sources.nomB, analysesB.valeur.size)
        ),
        visibles = visibles,
        representes = remember(visibles, rations, masques) {
            visibles + rations.filter { it.aliment.uuid !in masques }
        },
        boites = remember(visibles, analysesB.valeur, seche, ajoutes, valeursBoites.valeur) {
            mesuresBoites(visibles, analysesB.valeur, seche, ajoutes, valeursBoites.valeur)
        },
        nutrimentsAjoutables = remember(analyses.valeur, analysesB.valeur) {
            nutrimentsAjoutables(analyses.valeur + analysesB.valeur)
        },
        enAttente = analyses.enCours,
        enCours = analyses.enCours || analysesB.enCours || calculRations.enCours || valeursBoites.enCours
    )
}
