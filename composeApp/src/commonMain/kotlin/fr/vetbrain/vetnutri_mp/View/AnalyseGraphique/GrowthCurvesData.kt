package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys

/**
 * Publications des courbes (âge en semaines), retrouvées en comparant les coefficients aux figures :
 * figures 7 à 11 pour le chien, figure 1 pour le chat. Elles ne donnent pas les équations ajustées ici, et
 * commencent à 12 semaines chez le chien, à 8 chez le chat : avant, voir [recaler].
 */
internal const val REFERENCE_CROISSANCE_CHIEN =
    "Salt C, Morris PJ, German AJ, Wilson D, Lund EM, Cole TJ, Butterwick RF. Growth standard charts for monitoring " +
        "bodyweight in dogs of different sizes. PLoS ONE. 2017;12(9):e0182064. " +
        "https://doi.org/10.1371/journal.pone.0182064"
internal const val REFERENCE_CROISSANCE_CHAT =
    "Salt C, German AJ, Henzel KS, Butterwick RF. Growth standard charts for monitoring bodyweight in intact " +
        "domestic shorthair kittens from the USA. PLoS ONE. 2022;17(11):e0277531. " +
        "https://doi.org/10.1371/journal.pone.0277531"

/** Pesées publiées par les auteurs (licences CC BY 4.0 et CC BY 3.0). */
internal const val DONNEES_CROISSANCE_CHIEN =
    "Salt C, Morris PJ, German A, Wilson D, Lund EM, Cole TJ, Butterwick RF. Growth standard charts for monitoring " +
        "bodyweight in dogs of different sizes - SUPPORTING DATA. University of Liverpool. 2017. " +
        "https://doi.org/10.17638/datacat.liverpool.ac.uk/377"
internal const val DONNEES_CROISSANCE_CHAT =
    "German A, Salt C, Butterwick R. Growth standard charts for monitoring bodyweight in Domestic Shorthair kittens " +
        "- SUPPORTING DATA. University of Liverpool. 2021. https://doi.org/10.17638/datacat.liverpool.ac.uk/1456"

/** Écart réduit de chaque centile, dans l'ordre des courbes. */
private val ECARTS_REDUITS = listOf(-2.652, -2.054, -1.341, -0.674, 0.0, 0.674, 1.341, 2.054, 2.652)

/**
 * Début des courbes recalé sur les pesées publiées, de 6 semaines au début des figures ([raccord]), qui ne changent
 * pas. [base] et [pente] viennent de `docs/courbes_croissance/recaler_debut.py` : le relancer si les coefficients
 * changent.
 */
private fun recaler(
    raccord: Int, puissance: Int, base: Double, pente: Double, params: Array<out CurveParamP>
): List<CurveParamP> = params.mapIndexed { rang, param ->
    param.copy(debut = DebutRecale(raccord, puissance, base + pente * ECARTS_REDUITS[rang]))
}

private fun courbeChien(description: String, base: Double, pente: Double, vararg params: CurveParamP) = CurveP(
    description, recaler(12, 2, base, pente, params), REFERENCE_CROISSANCE_CHIEN, 12, DONNEES_CROISSANCE_CHIEN
)

private fun courbeChat(description: String, base: Double, pente: Double, vararg params: CurveParamP) = CurveP(
    description, recaler(8, 1, base, pente, params), REFERENCE_CROISSANCE_CHAT, 8, DONNEES_CROISSANCE_CHAT
)

/** Courbes de croissance du chien, par sexe et par classe de poids adulte. */
val courbesCroissanceChien = listOf(
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_FEMALE_LT_6_5, 0.00592, -0.00012,
        CurveParamP("0.4%", 1.109854, 12.08458, 1.810753),
        CurveParamP("2%", 1.535427, 14.0034, 1.597385),
        CurveParamP("9%", 2.039161, 15.27291, 1.562812),
        CurveParamP("25%", 2.616284, 16.01972, 1.537392),
        CurveParamP("50%", 3.211721, 15.877, 1.579648),
        CurveParamP("75%", 3.866406, 15.38784, 1.625081),
        CurveParamP("91%", 4.578398, 14.65672, 1.682141),
        CurveParamP("98%", 5.349884, 13.75693, 1.760424),
        CurveParamP("99.6%", 6.165964, 12.8673, 1.828332)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_MALE_LT_6_5, 0.01028, 0.00007,
        CurveParamP("0.4%", 1.272559, 12.78178, 2.038467),
        CurveParamP("2%", 1.687415, 14.07996, 1.904777),
        CurveParamP("9%", 2.255764, 15.48813, 1.754783),
        CurveParamP("25%", 2.91251, 16.3563, 1.731087),
        CurveParamP("50%", 3.699072, 16.83234, 1.719296),
        CurveParamP("75%", 4.561009, 16.77394, 1.749617),
        CurveParamP("91%", 5.447244, 16.18983, 1.775277),
        CurveParamP("98%", 6.330286, 15.13836, 1.820627),
        CurveParamP("99.6%", 7.250097, 14.11965, 1.82745)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_FEMALE_6_5_9, 0.00596, 0.00072,
        CurveParamP("0.4%", 2.863651, 16.3876, 1.835619),
        CurveParamP("2%", 3.459252, 16.58917, 1.845262),
        CurveParamP("9%", 4.189704, 16.83913, 1.823969),
        CurveParamP("25%", 4.971365, 16.67714, 1.835692),
        CurveParamP("50%", 5.885028, 16.33739, 1.786134),
        CurveParamP("75%", 6.76091, 15.82528, 1.882438),
        CurveParamP("91%", 7.816347, 15.42912, 1.900119),
        CurveParamP("98%", 8.969031, 15.0315, 1.936451),
        CurveParamP("99.6%", 10.213104, 14.70955, 1.943391)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_FEMALE_9_15, 0.00086, 0.00218,
        CurveParamP("0.4%", 3.935947, 19.21075, 1.68409),
        CurveParamP("2%", 5.565112, 20.72705, 1.629216),
        CurveParamP("9%", 7.121573, 20.5551, 1.66364),
        CurveParamP("25%", 8.647994, 19.88941, 1.686283),
        CurveParamP("50%", 10.151493, 18.98618, 1.717085),
        CurveParamP("75%", 11.604435, 18.076, 1.743606),
        CurveParamP("91%", 12.938343, 17.19162, 1.768996),
        CurveParamP("98%", 14.178662, 16.33742, 1.797089),
        CurveParamP("99.6%", 15.292909, 15.58999, 1.824913)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_FEMALE_15_30, 0.01755, 0.00265,
        CurveParamP("0.4%", 12.48477, 20.53315, 2.285163),
        CurveParamP("2%", 14.89311, 19.4463, 2.321938),
        CurveParamP("9%", 17.52067, 18.76811, 2.316963),
        CurveParamP("25%", 20.12642, 18.34083, 2.332147),
        CurveParamP("50%", 22.95002, 18.25048, 2.308356),
        CurveParamP("75%", 25.67431, 18.02113, 2.28165),
        CurveParamP("91%", 28.05483, 17.54262, 2.296781),
        CurveParamP("98%", 30.07991, 16.82682, 2.333136),
        CurveParamP("99.6%", 31.97356, 16.1728, 2.357102)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_FEMALE_30_40, 0.01369, 0.00180,
        CurveParamP("0.4%", 19.73027, 23.17412, 2.201269),
        CurveParamP("2%", 22.28789, 21.42993, 2.20492),
        CurveParamP("9%", 24.69983, 20.03905, 2.313005),
        CurveParamP("25%", 27.27341, 19.08208, 2.332765),
        CurveParamP("50%", 29.79266, 18.34165, 2.337946),
        CurveParamP("75%", 32.23491, 17.68342, 2.364681),
        CurveParamP("91%", 35.00966, 17.18375, 2.346992),
        CurveParamP("98%", 37.94763, 16.67522, 2.318143),
        CurveParamP("99.6%", 40.90867, 16.4006, 2.296036)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_MALE_6_5_9, 0.01096, 0.00013,
        CurveParamP("0.4%", 3.347141, 17.37989, 2.040052),
        CurveParamP("2%", 4.102578, 17.57553, 2.009356),
        CurveParamP("9%", 4.962623, 17.49206, 1.993075),
        CurveParamP("25%", 5.850609, 17.11389, 1.999331),
        CurveParamP("50%", 6.763033, 16.4929, 2.018385),
        CurveParamP("75%", 7.754581, 15.8306, 2.033104),
        CurveParamP("91%", 8.86195, 15.26972, 2.066372),
        CurveParamP("98%", 10.163427, 14.78888, 2.065822),
        CurveParamP("99.6%", 11.483938, 14.29, 2.088452)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_MALE_9_15, 0.01079, 0.00296,
        CurveParamP("0.4%", 3.899886, 19.13236, 1.930418),
        CurveParamP("2%", 5.984049, 20.14643, 1.967823),
        CurveParamP("9%", 8.058689, 19.93668, 1.954662),
        CurveParamP("25%", 9.846229, 19.27645, 2.022343),
        CurveParamP("50%", 11.590806, 18.56514, 2.046613),
        CurveParamP("75%", 13.263023, 17.86271, 2.06549),
        CurveParamP("91%", 14.746881, 16.89629, 2.110846),
        CurveParamP("98%", 16.172128, 15.87276, 2.149589),
        CurveParamP("99.6%", 17.471866, 14.94524, 2.197558)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_MALE_15_30, 0.01531, 0.00114,
        CurveParamP("0.4%", 14.24569, 21.71184, 2.494588),
        CurveParamP("2%", 18.17658, 20.35052, 2.479084),
        CurveParamP("9%", 21.85644, 19.68832, 2.425187),
        CurveParamP("25%", 25.18467, 19.15104, 2.358881),
        CurveParamP("50%", 28.14069, 18.80447, 2.365743),
        CurveParamP("75%", 31.03546, 18.58387, 2.298283),
        CurveParamP("91%", 33.55348, 18.07695, 2.276793),
        CurveParamP("98%", 35.93635, 17.49292, 2.234906),
        CurveParamP("99.6%", 38.02187, 16.82385, 2.191478)
    ),
    courbeChien(
        LocalizationKeys.Graph.CURVE_DOG_MALE_30_40, 0.01521, 0.00048,
        CurveParamP("0.4%", 23.20063, 24.57251, 2.338363),
        CurveParamP("2%", 26.14607, 22.2654, 2.399394),
        CurveParamP("9%", 29.25459, 20.79793, 2.426847),
        CurveParamP("25%", 32.24568, 19.60027, 2.406423),
        CurveParamP("50%", 34.91356, 18.56937, 2.444728),
        CurveParamP("75%", 37.58418, 17.9064, 2.443216),
        CurveParamP("91%", 40.59932, 17.33738, 2.429597),
        CurveParamP("98%", 43.82808, 16.94919, 2.413749),
        CurveParamP("99.6%", 47.07196, 16.65365, 2.365383)
    )
)

/** Courbes de croissance du chat, par sexe. */
val courbesCroissanceChat = listOf(
    courbeChat(
        LocalizationKeys.Graph.CURVE_CAT_MALE, 0.13439, -0.01637,
        CurveParamP("0.4%", 2.621383, 18.16063, 2.310782),
        CurveParamP("2%", 3.138453, 18.40044, 2.191952),
        CurveParamP("9%", 3.760312, 18.46435, 2.085706),
        CurveParamP("25%", 4.349757, 18.41921, 2.004995),
        CurveParamP("50%", 4.947434, 18.29311, 1.936083),
        CurveParamP("75%", 5.548362, 18.05176, 1.876363),
        CurveParamP("91%", 6.128, 17.57646, 1.831757),
        CurveParamP("98%", 6.747282, 16.90209, 1.778598),
        CurveParamP("99.6%", 7.266061, 16.24581, 1.733618)
    ),
    courbeChat(
        LocalizationKeys.Graph.CURVE_CAT_FEMALE, -0.05494, -0.00793,
        CurveParamP("0.4%", 2.177195, 16.09012, 1.736256),
        CurveParamP("2%", 2.44958, 15.96038, 1.709933),
        CurveParamP("9%", 2.850394, 16.07073, 1.629348),
        CurveParamP("25%", 3.304537, 16.46494, 1.540884),
        CurveParamP("50%", 3.88999, 17.46718, 1.44539),
        CurveParamP("75%", 4.597917, 18.81171, 1.351468),
        CurveParamP("91%", 5.364967, 19.83963, 1.287748),
        CurveParamP("98%", 6.523333, 22.34698, 1.179895),
        CurveParamP("99.6%", 7.582508, 24.24353, 1.12117)
    )
)

/** Nom de la courbe dans un document : « male-15-30 », « femelle-0-6.5 », ou « male » pour un chat. */
val CurveP.cle: String
    get() {
        val classe = description.substringAfter("Male").substringAfter("Female").replace("Lt", "0-")
        return (if ("Female" in description) "femelle" else "male") + if (classe.isEmpty()) "" else "-$classe"
    }

/** Courbes de croissance d'une espèce ; vide si elle n'en a pas. */
fun courbesCroissance(espece: Espece?): List<CurveP> = when (espece) {
    Espece.CHIEN -> courbesCroissanceChien
    Espece.CHAT -> courbesCroissanceChat
    else -> emptyList()
}

/**
 * Poids (kg) qui fixe la classe de poids de la courbe de croissance, pris chaque fois dans la consultation la plus
 * récente qui le renseigne : le poids adulte attendu (variable AW, pour un chiot), puis le poids idéal saisi, puis le
 * poids idéal estimé d'après le poids et la NEC, enfin le poids. Le poids idéal évite de classer trop haut un animal
 * en surpoids. À défaut de consultation pesée, [poidsDernierConnu].
 */
fun poidsReferenceCourbeCroissance(consultations: List<ConsultationEv>, poidsDernierConnu: Double?): Double? {
    val recentes = consultations.sortedByDescending { it.date }
    fun premier(valeur: (ConsultationEv) -> Double?): Double? =
        recentes.firstNotNullOfOrNull { consultation -> valeur(consultation)?.takeIf { it > 0.0 } }

    fun poidsAdulte(consultation: ConsultationEv) =
        consultation.suppVarp.firstOrNull { it.variable == VariableKind.AdultWeight }?.varue ?: consultation.pAdult

    fun poidsIdealEstime(consultation: ConsultationEv): Double? {
        val poids = consultation.weight ?: return null
        val nec = consultation.BCS ?: return null
        // Courbes du chien et du chat seulement : règle générale
        return CalculMetabolique.estimerPoidsIdeal(poids, nec, espece = null)
    }
    return premier(::poidsAdulte)
        ?: premier { it.idealWeight }
        ?: premier(::poidsIdealEstime)
        ?: premier { it.weight }
        ?: poidsDernierConnu
}

/** Courbes de la chienne puis du chien, par classe de poids adulte croissante. */
private val COURBES_CHIENNE = listOf(
    LocalizationKeys.Graph.CURVE_DOG_FEMALE_LT_6_5,
    LocalizationKeys.Graph.CURVE_DOG_FEMALE_6_5_9,
    LocalizationKeys.Graph.CURVE_DOG_FEMALE_9_15,
    LocalizationKeys.Graph.CURVE_DOG_FEMALE_15_30,
    LocalizationKeys.Graph.CURVE_DOG_FEMALE_30_40
)
private val COURBES_CHIEN_MALE = listOf(
    LocalizationKeys.Graph.CURVE_DOG_MALE_LT_6_5,
    LocalizationKeys.Graph.CURVE_DOG_MALE_6_5_9,
    LocalizationKeys.Graph.CURVE_DOG_MALE_9_15,
    LocalizationKeys.Graph.CURVE_DOG_MALE_15_30,
    LocalizationKeys.Graph.CURVE_DOG_MALE_30_40
)

/**
 * Index, dans [courbes], de la courbe de croissance proposée par défaut : celle du sexe de l'animal (celle du mâle si
 * [sexe] est null, non précisé) et, pour le chien, de sa classe de poids, fixée par [poidsReference] (en kg, voir
 * [poidsReferenceCourbeCroissance] ; au-delà de 40 kg, la classe 30-40 kg). Sans poids, la plus petite classe du
 * sexe. 0 si aucune courbe ne correspond.
 */
fun indexCourbeCroissanceParDefaut(courbes: List<CurveP>, sexe: Sex?, poidsReference: Double?): Int {
    val femelle = sexe == Sex.FEMELLE_ENTIERE || sexe == Sex.FEMELLE_STERILISEE
    val chat = courbes.any { it.description == LocalizationKeys.Graph.CURVE_CAT_MALE }
    val classe = when {
        poidsReference == null || poidsReference < 6.5 -> 0
        poidsReference < 9.0 -> 1
        poidsReference < 15.0 -> 2
        poidsReference < 30.0 -> 3
        else -> 4
    }
    val cle = when {
        chat -> if (femelle) LocalizationKeys.Graph.CURVE_CAT_FEMALE else LocalizationKeys.Graph.CURVE_CAT_MALE
        femelle -> COURBES_CHIENNE[classe]
        else -> COURBES_CHIEN_MALE[classe]
    }
    return courbes.indexOfFirst { it.description == cle }.coerceAtLeast(0)
}
