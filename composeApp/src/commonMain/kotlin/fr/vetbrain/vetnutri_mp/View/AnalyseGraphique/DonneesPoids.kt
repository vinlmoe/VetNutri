package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.finDuCone
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import io.github.koalaplot.core.xygraph.Point
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** Variation du poids attendue par semaine (%), tant que l'utilisateur n'en choisit pas une autre. */
const val DEFAULT_MIN_VARIATION_PERCENT: Double = 0.5
const val DEFAULT_MAX_VARIATION_PERCENT: Double = 2.0

private const val JOURS_PAR_AN = 365.25

/** Cône d'évolution du poids : sa pesée de [depart], et la variation attendue en % par semaine. */
internal data class ReglageCone(
    /** Null : pas de cône. */
    val depart: DepartDuCone? = null,
    val min: Double = DEFAULT_MIN_VARIATION_PERCENT,
    val max: Double = DEFAULT_MAX_VARIATION_PERCENT
)

/** Pesée d'où part un cône ; [objectif] : poids visé, s'il y en a un. */
internal data class DepartDuCone(val date: LocalDate, val poids: Double, val objectif: Double?)

/** Pesée d'un animal ; [uuid] : celui d'une pesée hors consultation, null pour le poids d'une consultation. */
internal data class PeseeAnimal(val date: LocalDate, val poids: Double, val uuid: String? = null) {
    val enConsultation: Boolean get() = uuid == null

    fun semainesDepuis(debut: LocalDate): Float = debut.daysUntil(date) / 7f
}

/** Pesées de l'animal, de la plus ancienne à la plus récente ; le même jour, celle de la consultation d'abord. */
internal fun AnimalEv.pesees(): List<PeseeAnimal> {
    val enConsultation = consultations.mapNotNull { consultation ->
        consultation.date?.let { date -> consultation.weight?.let { PeseeAnimal(date, it) } }
    }
    return (enConsultation + weightHistory.map { PeseeAnimal(it.date, it.value, it.uuid) }).sortedBy { it.date }
}

/** Une seule pesée par jour, la première. */
internal fun List<PeseeAnimal>.uneParJour(): List<PeseeAnimal> = distinctBy { it.date }

/** Âge en années et en mois, ou en mois la première année. */
internal fun texteAge(jours: Int): String {
    val mois = translate(LocalizationKeys.General.UNIT_MONTH)
    val age = jours / JOURS_PAR_AN
    val annees = age.toInt()
    if (annees < 1) return "${(jours / JOURS_PAR_MOIS).toInt()} $mois"
    val unite = translate(if (annees > 1) LocalizationKeys.General.UNIT_YEARS else LocalizationKeys.General.UNIT_YEAR)
    val reste = ((age - annees) * 12).toInt()
    return if (reste > 0) "$annees $unite $reste $mois" else "$annees $unite"
}

/** Bords du cône, chacun de la pesée de départ à sa fin. */
internal class ConeTrace(
    val lent: List<Point<Float, Float>>,
    val rapide: List<Point<Float, Float>>,
    val objectif: Float?
) {
    val points: List<Point<Float, Float>> get() = lent + rapide
}

/** Tracé du cône ; [abscisse] place sur l'axe horizontal un nombre de semaines écoulées depuis la pesée de départ. */
private fun ReglageCone.tracer(depart: DepartDuCone, abscisse: (Double) -> Float): ConeTrace {
    fun bord(pourcentage: Double): List<Point<Float, Float>> {
        val (semaines, poids) = finDuCone(depart.poids, depart.objectif, -pourcentage / 100)
        return listOf(Point(abscisse(0.0), depart.poids.toFloat()), Point(abscisse(semaines), poids.toFloat()))
    }
    val (lent, rapide) = listOf(abs(min), abs(max)).sorted()
    return ConeTrace(bord(lent), bord(rapide), depart.objectif?.toFloat())
}

/** Poids selon l'âge, en années dès que l'animal a plus d'un an ([enAnnees]), en mois avant. */
internal class PoidsSelonAge(
    val enAnnees: Boolean,
    val pesees: List<Point<Float, Float>>,
    /** Centiles de la courbe de croissance. */
    val references: List<List<Point<Float, Float>>>,
    val cone: ConeTrace?,
    val plageX: ClosedFloatingPointRange<Float>,
    val plageY: ClosedFloatingPointRange<Float>
)

/**
 * Prépare le graphique du poids d'un animal né le [naissance]. Ses axes couvrent les [pesees] et le cône ; sans pesée,
 * la première année de la [courbe]. Une pesée seule garde des axes assez larges pour plusieurs graduations.
 */
internal fun preparerPoidsSelonAge(
    naissance: LocalDate?,
    pesees: List<PeseeAnimal>,
    courbe: CurveP?,
    reglage: ReglageCone
): PoidsSelonAge {
    // Sans date de naissance, aucune pesée n'a de place sur l'axe
    val jours = naissance?.let { debut -> pesees.map { debut.daysUntil(it.date) } }.orEmpty()
    val enAnnees = jours.any { it / JOURS_PAR_AN > 1.0 }
    fun age(mois: Double): Float = (if (enAnnees) mois / 12 else mois).toFloat()

    val points = pesees.zip(jours) { pesee, jour ->
        Point((jour / if (enAnnees) JOURS_PAR_AN else JOURS_PAR_MOIS).toFloat(), pesee.poids.toFloat())
    }
    val agesTraces = courbe?.agesTraces.orEmpty()
    val references = courbe?.params.orEmpty().associate { param ->
        param.name to agesTraces.map { Point(age(it), calculerPoidsCroissance(param, it).toFloat()) }
    }
    val cone = if (naissance == null) null else reglage.depart?.let { depart ->
        val debut = naissance.daysUntil(depart.date)
        reglage.tracer(depart) { semaines -> age((debut + semaines * 7) / JOURS_PAR_MOIS) }
    }

    val ages = points.map { it.x }.ifEmpty { listOf(0f, 12f) } + cone?.points.orEmpty().map { it.x }
    val margeX = maxOf((ages.max() - ages.min()) * 0.05f, 0.5f)
    val poids = (points.ifEmpty { references[MEDIANE].orEmpty() } + cone?.points.orEmpty()).map { it.y } +
        listOfNotNull(cone?.objectif)
    val poidsMin = poids.minOrNull() ?: 0f
    val poidsMax = poids.maxOrNull() ?: 5f
    val margeY = maxOf((poidsMax - poidsMin) * 0.05f, poidsMax * 0.1f, 1f)
    return PoidsSelonAge(
        enAnnees = enAnnees,
        pesees = points,
        references = references.values.toList(),
        cone = cone,
        plageX = arrondirPlage((ages.min() - margeX)..(ages.max() + margeX)),
        plageY = arrondirPlage((poidsMin - margeY).coerceAtLeast(0f)..(poidsMax + margeY))
    )
}

/** Poids semaine après semaine, depuis la naissance ou le départ du cône : vue agrandie et document exporté. */
internal class PoidsParSemaine(
    val pesees: List<PeseeAnimal>,
    val points: List<Point<Float, Float>>,
    val plageX: ClosedFloatingPointRange<Float>,
    val plageY: ClosedFloatingPointRange<Float>,
    val cone: ConeTrace? = null,
    /** Centiles de la courbe de croissance, par nom. */
    val references: Map<String, List<Point<Float, Float>>> = emptyMap()
)

private fun List<PeseeAnimal>.parSemaine(debut: LocalDate): List<Point<Float, Float>> =
    map { Point(it.semainesDepuis(debut), it.poids.toFloat()) }

/** Pesées depuis le [depart] du cône, sur 26 semaines au moins. */
internal fun preparerZoomCone(
    pesees: List<PeseeAnimal>,
    reglage: ReglageCone,
    depart: DepartDuCone
): PoidsParSemaine {
    val suivies = pesees.uneParJour().filter { it.date >= depart.date }
    val points = suivies.parSemaine(depart.date)
    val cone = reglage.tracer(depart) { it.toFloat() }
    val tout = points + cone.points
    return PoidsParSemaine(
        pesees = suivies,
        points = points,
        plageX = 0f..maxOf(26f, tout.maxOf { it.x }),
        plageY = plagePoids(tout.map { it.y } + listOfNotNull(cone.objectif)),
        cone = cone
    )
}

/** Dernière semaine de la vue agrandie de la croissance. */
private const val FIN_CROISSANCE_SEMAINES = 70

/** Pesées depuis la [naissance], devant la [courbe] de croissance. */
internal fun preparerZoomCroissance(
    pesees: List<PeseeAnimal>,
    naissance: LocalDate,
    courbe: CurveP
): PoidsParSemaine {
    val points = pesees.parSemaine(naissance)
    val references = courbe.params.associate { param ->
        param.name to (DEBUT_COURBE_SEMAINES..FIN_CROISSANCE_SEMAINES).map {
            Point(it.toFloat(), calculerPoidsCroissanceSemaines(param, it.toDouble()).toFloat())
        }
    }
    return PoidsParSemaine(
        pesees = pesees,
        points = points,
        plageX = 0f..FIN_CROISSANCE_SEMAINES.toFloat(),
        plageY = plagePoids((points + references.values.flatten()).map { it.y }),
        references = references
    )
}
