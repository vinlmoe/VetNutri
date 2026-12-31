package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

// Destruction des nutriments pendant le procédé : constantes proposées, pertes saisies et courbes. Calcul pur.
// Modèle et sources : docs/FABRICATION_ALIMENT_COMPLET.tex.

/** D'où viennent les paramètres d'une cinétique. */
enum class FiabiliteCinetique {
    /** Constantes mesurées dans un aliment chauffé à des températures voisines de 121 °C. */
    MESUREE,
    /** Constantes mesurées dans d'autres conditions, extrapolées à 121 °C. */
    EXTRAPOLEE,
    /** Ordre de grandeur calé sur une perte observée, sans constante publiée retrouvée. */
    ESTIMEE,
    /** Valeur saisie par l'utilisateur. */
    SAISIE
}

/** Comment la perte d'un nutriment est connue. */
enum class ModePerte {
    /** Calculée par la cinétique et la perte d'extrusion. */
    CALCULEE,
    /** Perte totale saisie (dosage avant et après fabrication), répartie comme la perte calculée. */
    TOTALE,
    /** Perte saisie à certaines étapes ; les autres restent calculées. */
    PAR_ETAPE
}

/** Pourcentage qui a un sens : ni NaN, ni hors de 0 à 100. */
private fun Double.estUnePart(): Boolean = this in 0.0..100.0

/**
 * Destruction d'un nutriment : premier ordre, D (min pour perdre 90 % à [temperatureReference]) et
 * z (°C qui divisent D par 10). [perteExtrusion] et [pertePressage] (%) s'ajoutent à chaque étape
 * d'extrusion ou de pressage : cisaillement et oxydation, que la chaleur seule n'explique pas. Une
 * perte saisie ([mode]) prend la place du calcul.
 */
data class CinetiqueNutriment(
    /** Label du nutriment. */
    val nutriment: String,
    /** Null : pas de perte à la chaleur seule ; celles d'extrusion et de pressage s'appliquent. */
    val dReference: Double?,
    val temperatureReference: Double = ProfilThermique.TREF_F0,
    val z: Double = 25.0,
    val perteExtrusion: Double = 0.0,
    val fiabilite: FiabiliteCinetique = FiabiliteCinetique.SAISIE,
    val active: Boolean = true,
    /** Référence de la bibliographie de l'application citée pour une valeur saisie. */
    val biblioRefId: String? = null,
    /** Précision libre sur l'origine de la valeur (dosage, page, conditions). */
    val note: String = "",
    val mode: ModePerte = ModePerte.CALCULEE,
    /** Perte (%) d'une matière présente dès la première étape, pour [ModePerte.TOTALE]. */
    val perteTotale: Double? = null,
    /** Perte (%) de ce qui entre dans l'étape, par identifiant d'étape, pour [ModePerte.PAR_ETAPE]. */
    val pertesEtapes: Map<String, Double> = emptyMap(),
    /** Perte (%) propre à chaque pressage en granulés. */
    val pertePressage: Double = 0.0
) {
    /** D, z et pertes propres aux machines se lisent tous. */
    val constantesValables: Boolean
        get() = (dReference == null || (dReference.isFinite() && dReference > 0.0)) &&
            z.isFinite() && z > 0.0 && temperatureReference.isFinite() &&
            perteExtrusion.estUnePart() && pertePressage.estUnePart()

    val valable: Boolean
        get() = when (mode) {
            ModePerte.CALCULEE -> constantesValables
            // Les constantes ne servent qu'à répartir la perte : sans elles, elle va à l'étape la plus chaude
            ModePerte.TOTALE -> perteTotale != null && perteTotale.estUnePart()
            ModePerte.PAR_ETAPE -> constantesValables && pertesEtapes.values.all { it.estUnePart() }
        }

    /** Une perte saisie remplace le calcul, au moins à une étape. */
    val perteSaisie: Boolean
        get() = mode == ModePerte.TOTALE || (mode == ModePerte.PAR_ETAPE && pertesEtapes.isNotEmpty())

    /** Peut faire perdre quelque chose : les autres n'ont pas de courbe à montrer. */
    val agit: Boolean
        get() = active && valable && (perteSaisie || dReference != null || perteExtrusion > 0.0 || pertePressage > 0.0)

    /** La même cinétique sans perte saisie. */
    fun calculee(): CinetiqueNutriment = copy(mode = ModePerte.CALCULEE, perteTotale = null, pertesEtapes = emptyMap())

    /** Fraction qui reste après le cisaillement ou la filière de l'étape, chaleur à part. */
    private fun resteMecanique(type: TypeEtape): Double = when {
        !constantesValables -> 1.0
        type.cisaillement -> 1.0 - perteExtrusion / 100.0
        type.presse -> 1.0 - pertePressage / 100.0
        else -> 1.0
    }

    /** Logarithme de ce que la chaleur laisse à chaque point ; null : sans effet, ou constantes illisibles. */
    private fun lnChaleur(profil: ProfilThermique): DoubleArray? =
        if (constantesValables) dReference?.let { profil.lnRetention(it, temperatureReference, z) } else null

    /** Fraction conservée par chaque étape selon les seules constantes ; [ln] : [lnChaleur] du même profil. */
    private fun retentionsCalculees(profil: ProfilThermique, ln: DoubleArray?): DoubleArray {
        val reste = DoubleArray(profil.etapes.size) { resteMecanique(profil.etapes[it].type) }
        // Part de chaque étape dans la perte du contenu entier de l'emballage
        if (ln != null) for (i in 1 until ln.size) {
            val etape = profil.points[i].etape
            if (profil.points[i - 1].etape == etape) reste[etape] *= exp(ln[i] - ln[i - 1])
        }
        return reste
    }

    /** Pertes saisies mises à la place des [calculees], ou réparties comme elles. */
    private fun avecPertesSaisies(profil: ProfilThermique, calculees: DoubleArray): DoubleArray = when (mode) {
        ModePerte.CALCULEE -> calculees
        ModePerte.PAR_ETAPE -> DoubleArray(calculees.size) { i ->
            pertesEtapes[profil.etapes[i].id]?.let { 1.0 - it / 100.0 } ?: calculees[i]
        }
        ModePerte.TOTALE -> {
            val reste = 1.0 - (perteTotale ?: 0.0) / 100.0
            // Chaque étape garde sa part de la perte calculée (sur une échelle logarithmique, où
            // les pertes successives s'ajoutent)
            val poids = DoubleArray(calculees.size) { perteLog(calculees[it]) }
            val total = poids.sum()
            if (total > 1e-9) DoubleArray(calculees.size) { reste.pow(poids[it] / total) }
            else {
                val laPlusChaude = calculees.indices.maxByOrNull { profil.temperatureMax(it) }
                DoubleArray(calculees.size) { if (it == laPlusChaude) reste else 1.0 }
            }
        }
    }

    /** Fraction conservée par chaque étape (1 = aucune perte). */
    fun retentions(profil: ProfilThermique): DoubleArray =
        if (!active || !valable) DoubleArray(profil.etapes.size) { 1.0 }
        else avecPertesSaisies(profil, retentionsCalculees(profil, lnChaleur(profil)))

    /**
     * Fraction conservée à chaque point de la courbe, pour une matière présente dès l'étape
     * [depuis]. Dans une étape, une perte saisie suit l'allure de la perte calculée ; la perte
     * d'extrusion, ou une perte que rien n'explique, se répartit sur la durée de l'étape.
     */
    fun courbeRetention(profil: ProfilThermique, depuis: Int = 0): DoubleArray {
        val points = profil.points
        val resultat = DoubleArray(points.size) { 1.0 }
        if (!active || !valable) return resultat
        val lnChaleur = lnChaleur(profil)
        val calculees = retentionsCalculees(profil, lnChaleur)
        val finales = avecPertesSaisies(profil, calculees)
        var avant = 1.0
        var debut = 0.0
        for (i in points.indices) {
            val p = points[i]
            if (i == 0 || points[i - 1].etape != p.etape) {
                if (i > 0 && points[i - 1].etape >= depuis) avant *= finales[points[i - 1].etape]
                debut = lnChaleur?.get(i) ?: 0.0
            }
            if (p.etape < depuis) continue
            val etape = profil.etapes[p.etape]
            val duree = etape.dureeTotale
            val temps = if (duree <= 0.0) 1.0 else ((p.temps - profil.bornes[p.etape]) / duree).coerceIn(0.0, 1.0)
            fun auCoursDuTemps(reste: Double) =
                if (reste <= 0.0) (if (temps > 0.0) 0.0 else 1.0) else reste.pow(temps)
            val chaleur = if (lnChaleur == null) 1.0 else exp(lnChaleur[i] - debut)
            val calculee = chaleur * auCoursDuTemps(resteMecanique(etape.type))
            val finale = finales[p.etape]
            val poids = perteLog(calculees[p.etape])
            val enCours = when {
                finale == calculees[p.etape] -> calculee
                poids <= 1e-9 || finale <= 0.0 -> auCoursDuTemps(finale)
                else -> finale.pow(perteLog(calculee) / poids)
            }
            resultat[i] = avant * enCours
        }
        return resultat
    }

    companion object {
        /** Reste au-dessous duquel un nutriment est compté comme entièrement détruit. */
        private const val PRESQUE_RIEN = 1e-300

        /** Perte sur une échelle logarithmique, où les pertes successives s'ajoutent. */
        private fun perteLog(reste: Double): Double = -ln(reste.coerceAtLeast(PRESQUE_RIEN))

        /** Perte totale (%) d'une matière présente dès la première étape. */
        fun perteCumulee(retentions: DoubleArray): Double = 100.0 * (1.0 - retentions.fold(1.0) { r, e -> r * e })

        /**
         * Un nutriment dont la perte se saisit : ni eau, ni énergie (calculée), ni rapport, ni
         * somme (méthionine + cystéine suit ses deux acides aminés).
         */
        fun perteModifiable(nutriment: Nutrient): Boolean =
            nutriment != NutrientMain.ENERGIE && nutriment != NutrientMain.HUMIDITE && nutriment != NutrientMain.DM &&
                nutriment !is NutrientEnergy && nutriment !is NutrientAnalysis

        /**
         * Paramètres proposés, tous modifiables. Ils viennent d'autres aliments et d'autres
         * conditions que le procédé simulé : ils donnent un ordre de grandeur, pas une garantie.
         * Un nutriment absent de la liste est considéré comme stable. La publication de chaque
         * valeur est dans [SourcesThermiques] : une valeur changée ici s'y corrige aussi.
         */
        val PAR_DEFAUT: List<CinetiqueNutriment> = listOf(
            propose(NutrientVitam.VITB1, 165.0, 121.1, 26.0, 30.0, FiabiliteCinetique.MESUREE, pressage = 20.0),
            // Six laits stérilisés (D de 42 à 152 min) : plus lent que dans une purée de foie de bœuf (40 min)
            propose(NutrientVitam.VITA, 70.0, 121.0, 23.0, 40.0, FiabiliteCinetique.MESUREE, pressage = 8.0),
            propose(NutrientVitam.RETINOL, 70.0, 121.0, 23.0, 40.0, FiabiliteCinetique.MESUREE, pressage = 8.0),
            propose(NutrientVitam.VITC, 246.0, 121.1, 17.3, 50.0, FiabiliteCinetique.MESUREE),
            propose(NutrientVitam.VITB2, 540.0, 120.0, 34.0, 10.0, FiabiliteCinetique.MESUREE),
            propose(NutrientVitam.VITB5, 2340.0, 121.1, 24.5, 10.0, FiabiliteCinetique.MESUREE),
            // Acide folique du premix : aucune perte mesurée en boîte ; les folates naturels sont bien plus fragiles
            propose(NutrientVitam.VITB9, null, 121.1, 25.0, 20.0, FiabiliteCinetique.MESUREE),
            propose(NutrientVitam.VITB6, 2700.0, 121.1, 24.0, 25.0, FiabiliteCinetique.EXTRAPOLEE),
            // Aucune perte mesurée en boîte : gardée dans la liste pour que la stabilité ait sa source
            propose(NutrientVitam.VITB12, null, 121.1, 25.0, 0.0, FiabiliteCinetique.MESUREE),
            propose(NutrientVitam.VITE, 400.0, 121.1, 25.0, 10.0, FiabiliteCinetique.ESTIMEE),
            propose(NutrientVitam.VITD, null, 121.1, 25.0, 30.0, FiabiliteCinetique.ESTIMEE, pressage = 12.0),
            // Ménadione (K3) non enrobée d'un premix
            propose(NutrientVitam.VITK, null, 121.1, 25.0, 90.0, FiabiliteCinetique.MESUREE, pressage = 70.0),
            // Lysine disponible : aucune constante retrouvée, proposée mais inactive
            propose(AAEnum.LYSINE, 800.0, 121.1, 21.0, 0.0, FiabiliteCinetique.ESTIMEE).copy(active = false)
        )

        private fun propose(
            nutriment: Nutrient, d: Double?, temperature: Double, z: Double, extrusion: Double,
            fiabilite: FiabiliteCinetique, pressage: Double = 0.0
        ) = CinetiqueNutriment(nutriment.label, d, temperature, z, extrusion, fiabilite, pertePressage = pressage)

        /** Cinétique proposée pour ce nutriment (label) ; null : il est considéré comme stable. */
        fun proposee(nutriment: String): CinetiqueNutriment? = PAR_DEFAUT.firstOrNull { it.nutriment == nutriment }
    }
}
