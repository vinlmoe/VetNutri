package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain

// Du mélange de matières premières au produit fini : pertes du procédé et du stockage, eau, énergie.

/** Le référentiel n'a pas d'équation d'énergie des aliments complets. */
internal val ReferenceEv.sansEquationComplet: Boolean
    get() = equationDEcom?.equationScript.isNullOrBlank()

/** Fraction de chaque nutriment que laissent les étapes du procédé. */
internal class PertesProcede(cinetiques: List<CinetiqueNutriment>, profil: ProfilThermique) {
    private val etapes = profil.etapes.indices
    private val parLabel =
        cinetiques.filter { it.active && it.valable }.associate { it.nutriment to it.retentions(profil) }

    /** Fraction conservée par chaque étape ; null : aucune perte. */
    fun parEtape(nutriment: Nutrient): DoubleArray? {
        parLabel[nutriment.label]?.let { return it }
        // Somme de deux acides aminés : la perte du plus fragile, par prudence
        val composants = (nutriment as? NutrientAnalysis)?.acidesAmines.orEmpty().mapNotNull { parLabel[it.label] }
        return if (composants.isEmpty()) null else DoubleArray(etapes.count()) { e -> composants.minOf { it[e] } }
    }

    /** Fraction conservée à la fin, par matière selon son étape d'entrée. */
    fun parMatiere(nutriment: Nutrient, matieres: List<MatierePremiere>): DoubleArray {
        val parEtape = parEtape(nutriment)
        return DoubleArray(matieres.size) { i ->
            if (parEtape == null) 1.0 else (matieres[i].etape..etapes.last).fold(1.0) { r, e -> r * parEtape[e] }
        }
    }
}

/** Teneurs pour 100 g de chaque matière première (NaN : non renseignée) et part que le procédé en garde. */
internal class TeneursMatieres(val valeurs: DoubleArray, retentions: DoubleArray) {
    /** Zéro pour une teneur non renseignée. */
    val connues = DoubleArray(valeurs.size) { if (valeurs[it].isNaN()) 0.0 else valeurs[it] }
    val conservees = DoubleArray(valeurs.size) { connues[it] * retentions[it] }

    /** Au moins une matière donne cette teneur. */
    val renseignee: Boolean = valeurs.any { !it.isNaN() }
}

/** Un référentiel, ses seuils et ce que ses équations tirent des matières premières. */
internal class ReferentielCalcule(
    val reference: ReferenceEv,
    /** Nutriments qui ont un seuil. */
    val suivis: List<Nutrient>,
    val seuils: List<SeuilFormule>,
    /** Par label de nutriment. */
    val teneurs: Map<String, TeneursMatieres>,
    /** Énergie de chaque matière (kcal pour 100 g). */
    val energies: DoubleArray
) {
    /** Teneurs d'un nutriment calculé. */
    fun teneurs(nutriment: Nutrient): TeneursMatieres = teneurs.getValue(nutriment.label)
}

/** Les matières premières de [config] passées par le procédé, dans des parts qui restent à choisir ([Essai]). */
internal class MelangeFabrique(
    private val config: ConfigurationFabrication,
    private val pertes: PertesProcede,
    private val nutriments: List<Nutrient>,
    val referentiels: List<ReferentielCalcule>,
    private val equations: EquationSource
) {
    private val matieres = config.matieres
    private val etapes = config.procede.etapes

    /** Humidité (%) de chaque matière ; null : inconnue. */
    val humidites: List<Double?> = matieres.map { humiditeMatiere(it.aliment) }

    /** Matière sèche (%). Sans humidité connue, une matière compte comme sèche, ici comme dans le bilan. */
    val matieresSeches = DoubleArray(matieres.size) { 100.0 - (humidites[it] ?: 0.0) }

    /** Un aliment humide a ses propres vitesses de perte au stockage ; l'humidité dépend de la formule. */
    var humide = false

    /** Fraction gardée au stockage, la même pour toutes les matières : la perte touche le produit fini. */
    fun stockage(nutriment: Nutrient): Double =
        VitesseConservation.pour(nutriment.label, humide)?.retention(config.conservation) ?: 1.0

    /** Teneurs des matières après le procédé et, si [stocke], après le stockage. */
    fun conservees(r: ReferentielCalcule, nutriment: Nutrient, stocke: Boolean): DoubleArray {
        val conservees = r.teneurs(nutriment).conservees
        if (!stocke) return conservees
        val reste = stockage(nutriment)
        return DoubleArray(conservees.size) { conservees[it] * reste }
    }

    /** Bilan de matière pour [masse] kg de matières premières dans ces [parts]. */
    fun bilan(parts: DoubleArray, masse: Double): List<BilanMatiere> = bilanMatiere(etapes, List(etapes.size) { e ->
        matieres.indices.filter { matieres[it].etape == e && parts[it] > 0.0 }.map { i ->
            val part = parts[i] * masse
            EntreeMatiere(matieres[i].aliment.uuid, matieres[i].nom, part, part * (humidites[i] ?: 0.0) / 100.0)
        }
    })

    /** Produit fini de ces [parts] (somme 1). */
    inner class Essai(val parts: DoubleArray) {
        private val sortie = bilan(parts, 100.0).last()

        /** Masse (kg) obtenue de 100 kg de matières premières. */
        val masse: Double
            get() = sortie.masse

        val estHumide: Boolean
            get() = ActiviteEau.estHumide(sortie.humidite)

        /** Pour 100 g de produit fini, ce que donnent ces [valeurs] pour 100 g de chaque matière. */
        fun total(valeurs: DoubleArray): Double = parts.indices.sumOf { parts[it] * 100.0 * valeurs[it] } / masse

        /** Composition pour 100 g, avec les équations du référentiel [r], à la sortie d'usine ou après le stockage. */
        fun aliment(r: ReferentielCalcule, stocke: Boolean = false): AlimentEv {
            val aliment = AlimentEv(nom = "", typeAliment = FoodKind.COMPLET)
            fun teneur(nutriment: Nutrient) = total(conservees(r, nutriment, stocke))
            val proteines = teneur(NutrientMain.PROTEINE)
            nutriments.filter { r.teneurs(it).renseignee }.forEach { nutriment ->
                // Les acides aminés s'enregistrent en % des protéines
                if (nutriment !is AAEnum) aliment.setNutrient(nutriment, teneur(nutriment))
                else if (proteines > 0.0) aliment.setNutrient(nutriment, 100.0 * teneur(nutriment) / proteines)
            }
            aliment.setNutrient(NutrientMain.HUMIDITE, sortie.humidite)
            aliment.setNutrient(NutrientMain.DM, 100.0 - sortie.humidite)
            return aliment
        }

        /** Énergie de cet [aliment] pour 100 g : équation des aliments complets, ou somme des matières. */
        suspend fun energie(r: ReferentielCalcule, aliment: AlimentEv): Double {
            val somme = total(r.energies)
            if (config.energie == ModeEnergie.SOMME_MATIERES || r.reference.sansEquationComplet) return somme
            val calculee = AlimentRation(aliment = aliment, quantite = 100.0).getEnergie(r.reference, equations)
            return if (calculee.isFinite() && calculee > 0.0) calculee else somme
        }

        /** Part (%) du mélange dont la teneur n'est pas renseignée ; pour un rapport, le plus mal connu des deux. */
        fun partInconnue(r: ReferentielCalcule, nutriment: Nutrient): Double {
            val concernes = COMPOSANTS_RATIOS[nutriment]?.toList() ?: listOf(nutriment)
            return concernes.maxOf { c ->
                val valeurs = r.teneurs[c.label]?.valeurs ?: return@maxOf 0.0
                parts.indices.sumOf { if (valeurs[it].isNaN()) parts[it] else 0.0 } * 100.0
            }
        }

        /** Teneurs renseignées, avec les équations du premier référentiel. */
        fun teneurs(): List<TeneurProduit> {
            val r = referentiels.first()
            return nutriments.filter { r.teneurs(it).renseignee }.map { nutriment ->
                val t = r.teneurs(nutriment)
                val apports = DoubleArray(parts.size) { parts[it] * 100.0 * t.connues[it] }
                TeneurProduit(
                    nutriment = nutriment,
                    valeur = total(t.conservees),
                    sansPerte = apports.sum() / masse,
                    partInconnue = partInconnue(r, nutriment),
                    pertesParEtape = pertesParEtape(nutriment, apports),
                    retentionConservation = stockage(nutriment)
                )
            }
        }

        /** Ce que chaque étape fait perdre, en % des [apports] de toutes les matières. */
        private fun pertesParEtape(nutriment: Nutrient, apports: DoubleArray): List<Double> {
            val total = apports.sum()
            val parEtape = pertes.parEtape(nutriment)
            if (parEtape == null || total <= 0.0) return List(etapes.size) { 0.0 }
            val restant = apports.copyOf()
            return List(etapes.size) { e ->
                var perdu = 0.0
                for (i in restant.indices) if (matieres[i].etape <= e) {
                    val avant = restant[i]
                    restant[i] = avant * parEtape[e]
                    perdu += avant - restant[i]
                }
                100.0 * perdu / total
            }
        }
    }
}
