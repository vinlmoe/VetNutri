package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Export.TableauExporte
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import kotlinx.coroutines.withContext

/** Nutriments principaux de l'analyse détaillée et clé de leur nom, dans l'ordre d'affichage. */
internal val PRINCIPAUX_DETAILLES: List<Pair<Nutrient, String>> = listOf(
    NutrientMain.PROTEINE to LocalizationKeys.Chart.PROTEIN,
    NutrientMain.LIPIDE to LocalizationKeys.Chart.FAT,
    NutrientMain.GLUCIDE to LocalizationKeys.Chart.CARBOHYDRATES,
    NutrientMain.CELLULOSE to LocalizationKeys.Chart.CRUDE_FIBER,
    NutrientMain.CENDRE to LocalizationKeys.Chart.ASH,
    NutrientMain.HUMIDITE to LocalizationKeys.Chart.MOISTURE
)

/** Minéraux de l'analyse détaillée et clé de leur nom, dans l'ordre d'affichage. */
internal val MINERAUX_DETAILLES: List<Pair<Nutrient, String>> = listOf(
    NutrientMacro.CAL to LocalizationKeys.Minerals.CALCIUM,
    NutrientMacro.PHOS to LocalizationKeys.Minerals.PHOSPHORUS,
    NutrientMacro.MG to LocalizationKeys.Minerals.MAGNESIUM,
    NutrientMacro.NA to LocalizationKeys.Minerals.SODIUM,
    NutrientMacro.K to LocalizationKeys.Minerals.POTASSIUM
)

/** Nutriment créé par l'utilisateur, tel que l'analyse détaillée l'affiche. */
internal class NutrimentPersonnel(val nom: String, val valeur: Double, val unite: String)

/** Composition d'un aliment dans la base choisie ; l'humidité, en g pour 100 g, n'a pas de sens en matière sèche. */
internal class CompositionDetaillee(
    val nutriments: Map<Nutrient, Double>,
    val personnels: List<NutrimentPersonnel>
) {
    /** Rapports suivis et clé de leur nom ; vide sans phosphore. */
    val rapports: List<Pair<String, Double>>
        get() = listOf(
            LocalizationKeys.Chart.RATIO_CA_P to NutrientMacro.CAL,
            LocalizationKeys.Chart.RATIO_PROTEIN_PHOSPHORUS to NutrientMain.PROTEINE
        ).mapNotNull { (cle, nutriment) ->
            nutriments[NutrientMacro.PHOS]?.takeIf { it > 0 }?.let { cle to (nutriments[nutriment] ?: 0.0) / it }
        }
}

internal suspend fun compositionDetaillee(
    donnees: AlimentAnalyseData,
    enMatiereSeche: Boolean,
    reference: ReferenceEv?,
    equations: EquationSource?
): CompositionDetaillee {
    val portion = AlimentRation(aliment = donnees.aliment, quantite = 100.0)
    val teneurs = (PRINCIPAUX_DETAILLES + MINERAUX_DETAILLES).associate { (nutriment, _) ->
        nutriment to (portion.getNutrientWithComplementary(nutriment, equations, reference) ?: 0.0)
    }
    val seche = 100.0 - teneurs.getValue(NutrientMain.HUMIDITE)
    fun valeur(teneur: Double) =
        rameneeALaBase(teneur, seche, donnees.densiteEnergetique, enMatiereSeche) ?: 0.0
    return CompositionDetaillee(
        nutriments = buildMap {
            teneurs.forEach { (nutriment, teneur) ->
                if (nutriment != NutrientMain.HUMIDITE) put(nutriment, valeur(teneur))
                else if (!enMatiereSeche) put(nutriment, teneur)
            }
        },
        personnels = donnees.aliment.valMap.mapNotNull { (nutriment, quantite) ->
            if (nutriment !is CustomNutrient) null
            else NutrimentPersonnel(nutriment.nameToString(), valeur(quantite.value), uniteLisible(nutriment.unite))
        }.sortedBy { it.nom }
    )
}

/**
 * Tableau exporté de l'analyse détaillée : une mesure par ligne (densité, parts d'énergie, nutriments, rapports), un
 * aliment par colonne sous son repère, chaque valeur écrite par [nombre], « - » sans valeur.
 */
internal suspend fun tableauAnalyseDetaillee(
    aliments: List<AlimentAnalyseData>,
    reference: ReferenceEv?,
    equations: EquationSource,
    enMatiereSeche: Boolean,
    nombre: (Double) -> String
): TableauExporte? {
    if (aliments.isEmpty()) return null
    val memorisees = EquationsMemorisees(equations)
    val compositions = withContext(AppDispatchers.Default) {
        aliments.map { compositionDetaillee(it, enMatiereSeche, reference, memorisees) }
    }
    val base = baseAliments(enMatiereSeche)
    fun <T> ligne(libelle: String, colonnes: List<T>, valeur: (T) -> Double?): List<String> =
        listOf(libelle) + colonnes.map { colonne ->
            valeur(colonne)?.takeIf { it.isFinite() && it > 0 }?.let(nombre) ?: "-"
        }

    val lignes = buildList {
        add(ligne(translate(LocalizationKeys.Chart.ENERGY_DENSITY_LABEL), aliments) { it.densiteEnergetique })
        add(ligne(translate(LocalizationKeys.Chart.PROTEIN_ENERGY_PERCENT), aliments) { it.pourcentageProteines })
        add(ligne(translate(LocalizationKeys.Chart.FAT_ENERGY_PERCENT), aliments) { it.pourcentageLipides })
        (PRINCIPAUX_DETAILLES + MINERAUX_DETAILLES).forEach { (nutriment, cle) ->
            val humidite = nutriment == NutrientMain.HUMIDITE
            if (humidite && enMatiereSeche) return@forEach
            val unite = if (humidite) "g/100 g" else "g$base"
            add(ligne("${translate(cle)} ($unite)", compositions) { it.nutriments[nutriment] })
        }
        compositions.flatMap { c -> c.personnels.map { it.nom to it.unite } }.distinct().sortedBy { it.first }
            .forEach { (nom, unite) ->
                add(ligne("$nom ($unite$base)", compositions) { c -> c.personnels.find { it.nom == nom }?.valeur })
            }
        listOf(LocalizationKeys.Chart.RATIO_CA_P, LocalizationKeys.Chart.RATIO_PROTEIN_PHOSPHORUS).forEach { cle ->
            add(ligne(translate(cle), compositions) { c -> c.rapports.find { it.first == cle }?.second })
        }
    }
    return TableauExporte(
        titre = translate(LocalizationKeys.Chart.DETAILED_ANALYSIS_TITLE),
        note = translate("graphAliments.export.detailNote", base),
        entetes = listOf(translate("graphAliments.export.measure")) + aliments.map { it.graphLabel },
        lignes = lignes
    )
}
