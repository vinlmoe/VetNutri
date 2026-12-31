package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AnalyseBacteries
import fr.vetbrain.vetnutri_mp.Data.AvisFabrication
import fr.vetbrain.vetnutri_mp.Data.EtapeFabrication
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import kotlin.math.abs

// Noms et nombres de la fabrication d'un aliment, écrits de la même façon à l'écran et dans les exports.

/** Nom d'un nutriment (label). Le rétinol porte aussi celui de la vitamine A : il est précisé, les deux sont listés. */
internal fun nomNutriment(label: String): String =
    (NutrientResolver.AllNutrientResolver(label)?.let { nomTraduitNutriment(it) } ?: label) +
        // Le résolveur confond les deux étiquettes
        if (label == NutrientVitam.RETINOL.label) " (" + translate("fabrication.retinol") + ")" else ""

/** Nom donné à l'étape, sinon celui de son type. */
internal fun nomEtape(e: EtapeFabrication): String =
    e.nom.trim().ifEmpty { translate("fabrication.etape.${e.type.name}") }

internal val AvisFabrication.texte: String
    get() = translate("fabrication.avis.$cle", *arguments.toTypedArray())

/** Réductions décimales ; au-delà de douze, un nombre n'a plus de sens mesurable. */
internal fun nombreReductions(v: Double): String =
    if (v > AnalyseBacteries.REDUCTIONS_MONTREES) "> " + nombreCourt(AnalyseBacteries.REDUCTIONS_MONTREES, 0)
    else nombreCourt(v, 1)

/** Trois chiffres significatifs, sans notation scientifique. */
internal fun nombreSignificatif(v: Double): String {
    val a = abs(v)
    return nombreCourt(v, when {
        a >= 100.0 -> 0
        a >= 10.0 -> 1
        a >= 1.0 -> 2
        a >= 0.1 -> 3
        a >= 0.01 -> 4
        else -> 6
    })
}
