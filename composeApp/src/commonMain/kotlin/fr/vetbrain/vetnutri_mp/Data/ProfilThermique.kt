package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.dichotomie
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

// Températures du milieu et du produit pendant le procédé, et effets de la chaleur qui s'en déduisent. Calcul pur.
// Modèle et sources : docs/FABRICATION_ALIMENT_COMPLET.tex.

/** État à l'instant [temps] (min depuis le début) : température du milieu et du cœur du produit (°C). */
data class PointThermique(val temps: Double, val etape: Int, val milieu: Double, val produit: Double)

/** Effet de la chaleur compté en minutes équivalentes à [temperatureReference] °C ; [repere] : minutes à atteindre. */
enum class EffetThermique(val temperatureReference: Double, val z: Double, val repere: Double) {
    /** Valeur stérilisatrice. */
    F0(ProfilThermique.TREF_F0, ProfilThermique.Z_F0, ProfilThermique.F0_MINIMAL),
    /** Valeur pasteurisatrice. */
    P70(ProfilThermique.TREF_P70, ProfilThermique.Z_P70, ProfilThermique.P70_REPERE)
}

/** Effet que vise une étape faite pour assainir ; null pour les autres. */
val TypeEtape.effetVise: EffetThermique?
    get() = when (this) {
        TypeEtape.STERILISATION -> EffetThermique.F0
        TypeEtape.PASTEURISATION -> EffetThermique.P70
        else -> null
    }

/** Courbes de température de tout le procédé. */
class ProfilThermique(
    val etapes: List<EtapeFabrication>,
    val points: List<PointThermique>,
    /** Début de chaque étape (min), puis la fin de la dernière. */
    val bornes: List<Double>,
    /**
     * Température à chaque point de couches de même volume, des bords au cœur, quand une étape
     * chauffe le produit par conduction ; vide : le produit est homogène.
     */
    private val couches: List<DoubleArray> = emptyList()
) {
    val dureeTotale: Double
        get() = bornes.last()

    /**
     * Temps équivalent (min) au cœur à [temperatureReference], étape par étape : intégrale de
     * 10^((T − Tref) / z). Entre deux points la température est prise linéaire, et l'exponentielle
     * intégrée exactement.
     */
    fun tempsEquivalents(temperatureReference: Double, z: Double): DoubleArray {
        val cumul = cumulEquivalent(temperatureReference, z)
        val total = DoubleArray(etapes.size)
        for (i in 1 until points.size) total[points[i].etape] += cumul[i] - cumul[i - 1]
        return total
    }

    /** Minutes équivalentes de cet [effet] au cœur, étape par étape. */
    fun tempsEquivalents(effet: EffetThermique): DoubleArray = tempsEquivalents(effet.temperatureReference, effet.z)

    /** Cumul du temps équivalent au cœur à chaque point de la courbe. */
    fun cumulEquivalent(temperatureReference: Double, z: Double): DoubleArray = cumul(coeur, temperatureReference, z)

    /** Cumul de cet [effet] au cœur à chaque point de la courbe. */
    fun cumulEquivalent(effet: EffetThermique): DoubleArray = cumulEquivalent(effet.temperatureReference, effet.z)

    private val coeur: DoubleArray by lazy { DoubleArray(points.size) { points[it].produit } }

    private fun cumul(temperatures: DoubleArray, tRef: Double, z: Double): DoubleArray {
        val cumul = DoubleArray(points.size)
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            cumul[i] = cumul[i - 1] + if (a.etape != b.etape) 0.0
            else tempsEquivalent(b.temps - a.temps, temperatures[i - 1], temperatures[i], tRef, z)
        }
        return cumul
    }

    /**
     * Logarithme de la fraction d'un nutriment qui reste à chaque point, en moyenne sur tout le
     * produit : c'est ce que mesure un dosage sur le contenu mélangé d'une boîte. Les bords,
     * chauds plus longtemps, perdent plus que le cœur.
     */
    fun lnRetention(dReference: Double, temperatureReference: Double, z: Double): DoubleArray {
        val pertes = couches.ifEmpty { listOf(coeur) }.map { cumul(it, temperatureReference, z) }
        return DoubleArray(points.size) { i ->
            // Somme d'exponentielles prise par rapport à la plus grande : juste même si tout est détruit
            val moindre = pertes.minOf { it[i] }
            -moindre / dReference * LN10 + if (pertes.size == 1) 0.0
            else ln(pertes.sumOf { exp((moindre - it[i]) / dReference * LN10) } / pertes.size)
        }
    }

    /** Valeur stérilisatrice F0 : minutes équivalentes à 121,1 °C, z = 10 °C. */
    val f0: Double by lazy { tempsEquivalents(EffetThermique.F0).sum() }

    /** Valeur pasteurisatrice : minutes équivalentes à 70 °C, z = 7,5 °C. */
    val p70: Double by lazy { tempsEquivalents(EffetThermique.P70).sum() }

    /** Valeur à l'instant [temps] (min) d'une grandeur connue à chaque point. */
    fun valeurA(valeurs: DoubleArray, temps: Double): Double {
        val i = points.indexOfFirst { it.temps >= temps }
        if (i <= 0) return if (i == 0) valeurs.first() else valeurs.last()
        val a = points[i - 1].temps
        val b = points[i].temps
        return if (b <= a) valeurs[i] else valeurs[i - 1] + (valeurs[i] - valeurs[i - 1]) * (temps - a) / (b - a)
    }

    /** Température du cœur à l'instant [temps] (min). */
    fun temperatureA(temps: Double): Double = valeurA(coeur, temps)

    private val maximums: DoubleArray by lazy {
        DoubleArray(etapes.size) { Double.NEGATIVE_INFINITY }.also { plus ->
            points.forEach { plus[it.etape] = maxOf(plus[it.etape], it.produit) }
        }
    }

    /** Température la plus haute atteinte au cœur dans l'étape [i]. */
    fun temperatureMax(i: Int): Double = maximums[i]

    /** Température du cœur à la fin de l'étape [i]. */
    fun temperatureSortie(i: Int): Double = points.last { it.etape == i }.produit

    /** Température moyenne de tout le produit au début de l'étape [i], ou à sa fin. */
    fun temperatureMoyenne(i: Int, sortie: Boolean): Double {
        val k = if (sortie) points.indexOfLast { it.etape == i } else points.indexOfFirst { it.etape == i }
        return if (couches.isEmpty()) points[k].produit else couches.sumOf { it[k] } / couches.size
    }

    /** Temps (min) passé par le cœur entre [haut] et [bas] °C après son point le plus chaud. */
    fun dureeRefroidissement(haut: Double, bas: Double): Double {
        val sommet = coeur.indices.maxBy { coeur[it] }
        return (sommet + 1 until points.size).sumOf { i ->
            val chaud = maxOf(coeur[i - 1], coeur[i])
            val froid = minOf(coeur[i - 1], coeur[i])
            // Part du segment, pris droit, qui est dans la plage
            val part = if (chaud == froid) { if (chaud in bas..haut) 1.0 else 0.0 }
            else (minOf(chaud, haut) - maxOf(froid, bas)).coerceAtLeast(0.0) / (chaud - froid)
            (points[i].temps - points[i - 1].temps) * part
        }
    }

    companion object {
        const val TREF_F0 = 121.1
        const val Z_F0 = 10.0
        const val TREF_P70 = 70.0
        const val Z_P70 = 7.5

        /** F0 minimal d'une conserve peu acide (destruction de C. botulinum). */
        const val F0_MINIMAL = 3.0

        /** 70 °C pendant 2 min : repère usuel d'une pasteurisation (Listeria monocytogenes). */
        const val P70_REPERE = 2.0

        /**
         * Refroidissement rapide d'un plat cuit : de 63 à 10 °C au cœur en 2 h au plus (restauration
         * collective, arrêté du 21 décembre 2009).
         */
        const val FROID_HAUT = 63.0
        const val FROID_BAS = 10.0
        const val FROID_DUREE_MAX = 120.0

        private val LN10 = ln(10.0)

        /** Minutes équivalentes à [tRef] d'un trajet linéaire de [de] à [vers] en [duree] minutes. */
        fun tempsEquivalent(duree: Double, de: Double, vers: Double, tRef: Double, z: Double): Double {
            if (duree <= 0.0) return 0.0
            val x1 = (de - tRef) / z * LN10
            val x2 = (vers - tRef) / z * LN10
            return duree * if (abs(x2 - x1) < 1e-9) exp(x1) else (exp(x2) - exp(x1)) / (x2 - x1)
        }
    }
}

/**
 * Réponse d'un endroit du produit à un milieu dont la température change en ligne droite. [j] est le
 * facteur de retard de cet endroit. Au-delà de 1, quatre retards du premier ordre se suivent : trois
 * courts, puis τ, réglés pour que l'écart au milieu devienne exactement j·exp(−t/τ). Cette suite
 * reste à 0,1 à 1,3 °C, en moyenne, de la conduction complète (série de Fourier) dans une plaque, un
 * boudin ou une boîte, au chauffage comme au refroidissement ; avec deux retards seulement, la
 * stérilisation acquise pendant le refroidissement serait sous-estimée, jusqu'à 45 %. En dessous
 * de 1, l'endroit est près du bord et suit le milieu pour la part 1 − j. Solutions exactes, quel
 * que soit le pas.
 */
internal class ReponseThermique(temperature: Double) {
    /** Sortie de chaque retard (j > 1) ; le premier seul sert quand j ≤ 1. */
    private val etages = DoubleArray(ETAGES) { temperature }
    var temperature = temperature
        private set
    private var jPrecedent = 1.0

    /** Constantes de temps (min) des quatre retards pour [tauCourant] et [jCourant]. */
    private val constantes = DoubleArray(ETAGES)
    private var tauCourant = Double.NaN
    private var jCourant = Double.NaN
    private val poids = DoubleArray(ETAGES)
    private val chutes = DoubleArray(ETAGES)

    /** Le même état, à faire avancer à part. */
    fun copie(): ReponseThermique = ReponseThermique(temperature).also {
        etages.copyInto(it.etages)
        it.jPrecedent = jPrecedent
    }

    /** À appeler au début de chaque étape : un produit homogène repart d'une température unique. */
    fun entrer(j: Double) {
        if (jPrecedent == 1.0 || j == 1.0 || (jPrecedent > 1.0) != (j > 1.0)) etages.fill(temperature)
        jPrecedent = j
    }

    /** Impose la température [valeur], sans retard. */
    fun placer(valeur: Double) {
        etages.fill(valeur)
        temperature = valeur
    }

    /** Avance de [h] minutes ; le milieu part de [milieu] et change de [pente] °C par minute. */
    fun avancer(h: Double, milieu: Double, pente: Double, tau: Double, j: Double) {
        if (h <= 0.0) return
        if (j <= 1.0) {
            etages[0] = milieu + pente * (h - tau) + (etages[0] - milieu + pente * tau) * exp(-h / tau)
            temperature = (1.0 - j) * (milieu + pente * h) + j * etages[0]
            return
        }
        if (j != jCourant || tau != tauCourant) regler(tau, j)
        for (m in 0 until ETAGES) chutes[m] = exp(-h / constantes[m])
        // Chaque retard reçoit une droite et des exponentielles, et en rend une de plus
        var origine = milieu
        for (k in 0 until ETAGES) {
            origine -= pente * constantes[k]
            poids[k] = etages[k] - origine
            for (m in 0 until k) {
                poids[m] *= constantes[m] / (constantes[m] - constantes[k])
                poids[k] -= poids[m]
            }
            etages[k] = origine + pente * h
            for (m in 0..k) etages[k] += poids[m] * chutes[m]
        }
        temperature = etages[ETAGES - 1]
    }

    private fun regler(tau: Double, j: Double) {
        val courts = partDesCourts(j)
        for (k in 0 until ETAGES - 1) constantes[k] = tau * courts * ECARTS[k]
        constantes[ETAGES - 1] = tau
        tauCourant = tau
        jCourant = j
    }

    private companion object {
        const val ETAGES = 4

        /** Rapport entre deux retards courts : presque égaux, mais distincts pour la solution exacte. */
        const val ECARTEMENT = 1.06

        /** Chaque retard court, rapporté au premier. */
        val ECARTS = DoubleArray(ETAGES - 1) { ECARTEMENT.pow(it) }

        /** Premier retard court, rapporté à τ, qui donne le facteur de retard [j] : 1/j = Π (1 − τₖ/τ). */
        fun partDesCourts(j: Double): Double = dichotomie(0.0, 1.0 / ECARTS.last(), 60) { part ->
            var produit = 1.0
            for (ecart in ECARTS) produit *= 1.0 - part * ecart
            produit > 1.0 / j
        }
    }
}

/** Facteur de retard au cœur d'une boîte cylindrique chauffée par conduction, surface à la température du milieu. */
const val RETARD_CONDUCTION = 2.0397

/**
 * Écart au milieu, rapporté à celui du cœur, de huit couches de même volume d'un cylindre chauffé par
 * conduction (premier terme de la solution : J0(2,405 r/R) × cos(πz/H)), des bords au cœur.
 */
private val COUCHES = doubleArrayOf(0.0122, 0.0488, 0.0987, 0.1643, 0.2491, 0.3600, 0.5110, 0.7548)

/**
 * Facteur de retard de chaque couche : 1 partout pour un produit homogène, conduction pure à
 * [RETARD_CONDUCTION]. Un retard plus grand vient d'ailleurs (montée du milieu, vide de tête) :
 * il n'écarte pas davantage les bords du cœur.
 */
private fun retardsDesCouches(j: Double): DoubleArray {
    val part = partConduction(j)
    return DoubleArray(COUCHES.size) { (1.0 + part * (RETARD_CONDUCTION * COUCHES[it] - 1.0)).coerceAtLeast(0.0) }
}

/** Part de la conduction dans le retard du cœur : 0 pour un produit homogène, 1 à [RETARD_CONDUCTION]. */
private fun partConduction(j: Double): Double = ((j - 1.0) / (RETARD_CONDUCTION - 1.0)).coerceAtMost(1.0)

/** Points par phase (montée, palier) : resserrés au début, où la température change le plus vite. */
private const val POINTS_PAR_PHASE = 120

/** Courbes de température du procédé. Les étapes doivent être valables ([erreursEtape]). */
fun simulerProcede(procede: ProcedeFabrication): ProfilThermique = SimulationThermique(procede).profil()

/** Fait passer le produit par chaque étape et note les températures du milieu, du cœur et des couches. */
private class SimulationThermique(private val procede: ProcedeFabrication) {
    private val points = mutableListOf<PointThermique>()
    private val bornes = mutableListOf(0.0)
    private val coeur = ReponseThermique(procede.temperatureInitiale)

    /** Des bords au cœur ; vide quand aucune étape ne chauffe par conduction. */
    private val couches =
        if (procede.etapes.none { it.retard > 1.0 && it.inertie > 0.0 }) emptyList()
        else List(COUCHES.size) { ReponseThermique(procede.temperatureInitiale) }
    private val temperatures = couches.map { mutableListOf<Double>() }

    /** Humidité (%) visée par la dernière étape qui en a une. */
    private var humidite: Double? = null

    fun profil(): ProfilThermique {
        procede.etapes.forEachIndexed(::parcourir)
        return ProfilThermique(procede.etapes, points, bornes, temperatures.map { it.toDoubleArray() })
    }

    /** Tout le produit à la même température. */
    private fun placer(temperature: Double) {
        coeur.placer(temperature)
        couches.forEach { it.placer(temperature) }
    }

    private inline fun noter(point: PointThermique, couche: (Int) -> Double) {
        points += point
        for (c in couches.indices) temperatures[c] += couche(c)
    }

    private fun parcourir(i: Int, e: EtapeFabrication) {
        val depart = coeur.temperature
        val instantane = e.inertie <= 0.0
        val retards = retardsDesCouches(e.retard)
        val conduction = partConduction(e.retard)
        val gel = if (e.gele) CourbeCongelation(e, depart) else null
        var temps = bornes.last()
        var milieu = if (e.montee > 0.0) depart else e.consigne

        /** Le milieu change de [pente] °C par minute pendant [duree] minutes. */
        fun phase(duree: Double, pente: Double) {
            if (duree <= 0.0) return
            val origine = temps
            var ecoule = 0.0
            for (p in 1..POINTS_PAR_PHASE) {
                val fraction = p.toDouble() / POINTS_PAR_PHASE
                val t = duree * fraction * fraction
                val h = t - ecoule
                if (!instantane) {
                    coeur.avancer(h, milieu, pente, e.inertie, e.retard)
                    couches.forEachIndexed { c, x -> x.avancer(h, milieu, pente, e.inertie, retards[c]) }
                }
                milieu += pente * h
                ecoule = t
                if (instantane) placer(milieu)
                // Le cœur attend la glace ; les couches le suivent, plus près du froid
                val produit = gel?.avancer(h, milieu, coeur.temperature) ?: coeur.temperature
                noter(PointThermique(origine + t, i, milieu, produit)) { c ->
                    val couche = couches[c].temperature
                    gel?.couche(COUCHES[c], conduction, milieu, couche) ?: couche
                }
            }
            temps = origine + duree
        }

        coeur.entrer(e.retard)
        couches.forEachIndexed { c, x -> x.entrer(retards[c]) }
        if (instantane && gel == null) placer(milieu)
        noter(PointThermique(temps, i, milieu, coeur.temperature)) { couches[it].temperature }
        phase(e.montee, e.pente(depart))
        milieu = e.consigne
        phase(e.duree, 0.0)
        bornes += temps
        if (gel != null && gel.commencee) {
            coeur.placer(points.last().produit)
            couches.forEachIndexed { c, x -> x.placer(temperatures[c].last()) }
        }
        // L'étape d'après reçoit le produit refroidi par l'évaporation à la filière
        if (e.type == TypeEtape.EXTRUSION)
            placer(temperatureApresDetente(coeur.temperature, humidite, e.humiditeSortie))
        humidite = e.humiditeSortie ?: humidite
    }
}
