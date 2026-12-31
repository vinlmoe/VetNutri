package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Data.ProfilThermique.Companion.tempsEquivalent
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.dichotomie
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Comment régler l'inertie et le facteur de retard d'une étape : d'après les dimensions de
// l'emballage, ou d'après des températures mesurées au cœur. Calcul pur, sans interface ni base.

/**
 * Inertie (min) et facteur de retard du cœur, au sens d'[EtapeFabrication] ; [congelation] : temps
 * de congélation (min) d'un milieu qui gèle.
 */
data class Penetration(val inertie: Double, val retard: Double, val congelation: Double? = null)

/** Forme du contenu ; les dimensions sont en millimètres. */
enum class FormeEmballage(val dimensions: Int) {
    /** Diamètre et hauteur. */
    BOITE(2),
    /** Longueur, largeur et épaisseur d'une barquette ou d'un sachet. */
    BARQUETTE(3),
    /** Diamètre d'un boudin, bien plus long que large. */
    BOUDIN(1);

    /** Autant de [valeurs] que cette forme a de dimensions, toutes utilisables. */
    internal fun accepte(valeurs: List<Double>): Boolean =
        valeurs.size == dimensions && valeurs.all { it.isFinite() && it > 0.0 }
}

/**
 * Ce qui chauffe ou refroidit l'emballage. [coefficient] : échange de chaleur en surface
 * (W/m²·K). Plus il est faible, plus la surface reste loin de la température du milieu.
 */
enum class MilieuEchange(val coefficient: Double) {
    /** Vapeur pure qui se condense : la surface prend aussitôt sa température. */
    VAPEUR(5000.0),
    /** Eau ou mélange vapeur-air. Mohamed (2007) : 137 ± 7 pour des boîtes refroidies dans l'eau. */
    EAU(137.0),
    /**
     * Air soufflé à 3 m/s sur 60 à 100 mm de diamètre (corrélation de Churchill et Bernstein : 20 à
     * 26 ; 11 à 14 à 1 m/s).
     */
    AIR_PULSE(21.0),
    /** Air sans mouvement, rayonnement compris (corrélation de Churchill et Chu : 8 à 13). */
    AIR_CALME(10.0)
}

/**
 * Milieu courant d'une étape pour cet emballage : barquettes et sachets demandent une
 * contre-pression, sans vapeur pure.
 */
fun milieuCourant(etape: TypeEtape, forme: FormeEmballage): MilieuEchange =
    if (etape == TypeEtape.STERILISATION && forme == FormeEmballage.BOITE) MilieuEchange.VAPEUR else MilieuEchange.EAU

/**
 * Pénétration de la chaleur par conduction jusqu'au cœur : solution exacte de Fourier avec un
 * échange [echange] (W/m²·K) en surface. Un contenu liquide, qui bouge, chauffe plus vite. Null si
 * une valeur n'est pas valable.
 */
fun penetrationEmballage(
    forme: FormeEmballage,
    dimensions: List<Double>,
    produit: ProprietesThermiques,
    echange: Double = MilieuEchange.VAPEUR.coefficient
): Penetration? {
    val grandeurs = listOf(echange, produit.conductivite, produit.diffusivite)
    if (!forme.accepte(dimensions) || grandeurs.any { !it.isFinite() || it <= 0.0 }) return null
    val demis = dimensions.map { it / 2000.0 }
    val series = demis.mapIndexed { i, demi ->
        val biot = echange * demi / produit.conductivite
        val ronde = forme == FormeEmballage.BOUDIN || (forme == FormeEmballage.BOITE && i == 0)
        (if (ronde) serieCylindre(biot) else seriePlaque(biot)) to produit.diffusivite / (demi * demi)
    }

    /** Écart au milieu, de 1 à 0, au cœur après [secondes] : produit des directions. */
    fun ecart(secondes: Double): Double = series.fold(1.0) { produitEcarts, (serie, vitesse) ->
        produitEcarts *
            serie.sumOf { (racine, poids) -> poids * exp(-racine * racine * vitesse * secondes) }.coerceIn(0.0, 1.0)
    }

    /** Instant (s) où il reste au cœur la part [part] de l'écart de départ. */
    fun instant(part: Double): Double {
        var fin = demis.min().pow(2) / produit.diffusivite
        while (ecart(fin) > part) fin *= 2
        return dichotomie(0.0, fin, 80) { ecart(it) > part }
    }
    // Droite de pénétration entre 30 et 3 % de l'écart de départ : la partie qui stérilise
    val t1 = instant(0.3)
    val t2 = instant(0.03)
    val tau = (t2 - t1) / ln(10.0)
    return Penetration(tau / 60.0, (0.3 * exp(t1 / tau)).coerceIn(1.0, RETARD_MAX))
}

/**
 * Part de l'écart entre le milieu et le départ où prendre les propriétés du produit, constantes dans
 * la solution de Fourier. Face à la conduction calculée avec des propriétés qui varient avec la
 * température (différences finies, quatre boîtes), 0,3 redonne F0 et le refroidissement à 8 % près.
 */
private const val PART_REFERENCE = 0.3

/**
 * [penetrationEmballage] pour un produit de [composition] connue, qui part de [depart] dans un milieu
 * à [consigne] (°C) ; assez froid, le milieu le gèle.
 */
fun penetrationEmballage(
    forme: FormeEmballage,
    dimensions: List<Double>,
    composition: CompositionProduit,
    depart: Double,
    consigne: Double,
    milieu: MilieuEchange
): Penetration? {
    val produit = proprietesThermiques(composition, consigne + PART_REFERENCE * (depart - consigne)) ?: return null
    val penetration = penetrationEmballage(forme, dimensions, produit, milieu.coefficient) ?: return null
    if (consigne > MILIEU_CONGELATION_MAX) return penetration
    val chaleurs = chaleursCongelation(composition) ?: return penetration
    return penetration.copy(
        congelation = tempsCongelation(forme, dimensions, chaleurs, milieu.coefficient, depart, consigne)
    )
}

/** Termes gardés dans chaque série ; les suivants s'éteignent bien avant 30 % d'écart. */
private const val TERMES = 5

/** Racine de [f] entre [bas], où elle est négative, et [haut]. */
private inline fun racine(bas: Double, haut: Double, f: (Double) -> Double): Double =
    dichotomie(bas, haut, 60) { f(it) < 0.0 }

/** Racines de β tan β = Bi et poids de chaque terme au centre d'une plaque ; Bi compté sur la demi-épaisseur. */
private fun seriePlaque(biot: Double): List<Pair<Double, Double>> = List(TERMES) { n ->
    // β sin β − Bi cos β change de signe une fois entre nπ et nπ + π/2
    val signe = if (n % 2 == 0) 1.0 else -1.0
    val b = racine(n * PI, n * PI + PI / 2) { signe * (it * sin(it) - biot * cos(it)) }
    b to 4.0 * sin(b) / (2.0 * b + sin(2.0 * b))
}

/** Zéros de J0 et de J1, qui encadrent les racines de β J1(β) = Bi J0(β). */
private val ZEROS_J0 = doubleArrayOf(2.404826, 5.520078, 8.653728, 11.791534, 14.930918)
private val ZEROS_J1 = doubleArrayOf(0.0, 3.831706, 7.015587, 10.173468, 13.323692)

/** Même série au centre d'un cylindre infini ; Bi compté sur le rayon. */
private fun serieCylindre(biot: Double): List<Pair<Double, Double>> = List(TERMES) { n ->
    val signe = if (n % 2 == 0) 1.0 else -1.0
    val b = racine(ZEROS_J1[n], ZEROS_J0[n]) { signe * (it * bessel(1, it) - biot * bessel(0, it)) }
    val j0 = bessel(0, b)
    val j1 = bessel(1, b)
    b to 2.0 * j1 / (b * (j0 * j0 + j1 * j1))
}

/** Fonction de Bessel J0 ou J1 par sa forme intégrale : exacte à la précision des nombres pour x < 20. */
private fun bessel(ordre: Int, x: Double): Double {
    val pas = 48
    fun f(i: Int) = (i * PI / pas).let { cos(ordre * it - x * sin(it)) }
    return ((f(0) + f(pas)) / 2 + (1 until pas).sumOf { f(it) }) / pas
}

/** Température relevée au cœur, [temps] minutes après le début de l'étape où la mesure commence. */
data class MesureTemperature(val temps: Double, val temperature: Double)

/** Relevés lus, triés, et nombre de lignes qui n'en sont pas. */
data class LectureMesures(val mesures: List<MesureTemperature>, val lignesIgnorees: Int)

private val ESPACES = Regex("\\s+")

/**
 * Lit « minutes ; °C » par ligne, collé d'un tableur, d'un enregistreur ou saisi. Séparateur :
 * point-virgule, tabulation, espace, ou une virgule seule si les décimales sont des points. Une
 * ligne qui ne donne pas deux nombres est ignorée et comptée ; un titre en première ligne ne
 * l'est pas.
 */
fun lireMesures(texte: String): LectureMesures {
    val mesures = mutableListOf<MesureTemperature>()
    var ignorees = 0
    texte.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, ligne ->
        val champs = ligne.split(';', '\t').takeIf { it.size > 1 }
            ?: ligne.split(ESPACES).takeIf { it.size > 1 }
            ?: ligne.split(',')
        val nombres = champs.filter { it.isNotBlank() }.map { champ -> champ.enNombre()?.takeIf { it.isFinite() } }
        val temps = nombres.getOrNull(0)
        val temperature = nombres.getOrNull(1)
        if (nombres.size == 2 && temps != null && temperature != null && temps >= 0.0 && temperature in -80.0..300.0)
            mesures += MesureTemperature(temps, temperature)
        else if (i > 0 || nombres.any { it != null }) ignorees++
    }
    return LectureMesures(mesures.distinctBy { it.temps }.sortedBy { it.temps }, ignorees)
}

/** Minutes équivalentes de cet [effet] pour ces [temperatures], prises linéaires d'un relevé à l'autre. */
private fun effetCumule(mesures: List<MesureTemperature>, temperatures: DoubleArray, effet: EffetThermique): Double =
    (1 until mesures.size).sumOf { i ->
        val duree = mesures[i].temps - mesures[i - 1].temps
        tempsEquivalent(duree, temperatures[i - 1], temperatures[i], effet.temperatureReference, effet.z)
    }

/** Minutes équivalentes des températures mesurées. */
private fun effetCumule(mesures: List<MesureTemperature>, effet: EffetThermique): Double =
    effetCumule(mesures, DoubleArray(mesures.size) { mesures[it].temperature }, effet)

/** Effet compté sur les relevés d'une étape : celui qu'elle vise, sinon F0. */
private val EtapeFabrication.effet: EffetThermique
    get() = type.effetVise ?: EffetThermique.F0

/** Les mesures d'un procédé face à son calcul. */
data class ComparaisonMesures(
    /** Relevés, comptés du début du procédé. */
    val mesures: List<MesureTemperature>,
    /** Écart quadratique moyen (°C) entre le calcul et les mesures. */
    val ecart: Double,
    /** Ce que comptent [effetMesure] et [effetCalcule], selon l'étape mesurée. */
    val effet: EffetThermique,
    val effetMesure: Double,
    /** Effet calculé sur la même durée que les mesures. */
    val effetCalcule: Double
)

/** Compare [profil] aux relevés de [procede] ; null sans mesures, ou si leur étape n'est plus dans le procédé. */
fun comparerMesures(procede: ProcedeFabrication, profil: ProfilThermique): ComparaisonMesures? {
    val etape = procede.etapes.indexOfFirst { it.id == procede.etapeMesures }
    if (etape < 0) return null
    val placees = procede.mesures.map { it.copy(temps = profil.bornes[etape] + it.temps) }
        .filter { it.temps <= profil.dureeTotale + 1e-9 }
    if (placees.isEmpty()) return null
    val effet = procede.etapes[etape].effet
    val cumul = profil.cumulEquivalent(effet)
    return ComparaisonMesures(
        mesures = placees,
        ecart = sqrt(placees.sumOf { (profil.temperatureA(it.temps) - it.temperature).pow(2) } / placees.size),
        effet = effet,
        effetMesure = effetCumule(placees, effet),
        effetCalcule = profil.valeurA(cumul, placees.last().temps) - profil.valeurA(cumul, placees.first().temps)
    )
}

/** Résultat d'un calage : le procédé réglé, et l'écart qui reste avec les mesures. */
data class Calage(
    val procede: ProcedeFabrication,
    /** Étapes dont l'inertie et le retard ont été réglés. */
    val etapesReglees: List<EtapeFabrication>,
    val comparaison: ComparaisonMesures,
    /** Température du cœur au début de la mesure : relevée (null si la mesure commence plus tard) et calculée. */
    val entreeMesuree: Double?,
    val entreeCalculee: Double
)

/** Relevés nécessaires pour régler les deux paramètres d'une étape. */
const val MESURES_MINIMUM = 3

/** Effet (min) sous lequel l'étape ne stérilise ni ne pasteurise : seules les températures comptent. */
private const val EFFET_NEGLIGEABLE = 0.1

/**
 * Règle l'inertie et le facteur de retard de l'étape [etapeId], puis de celles qui suivent tant que
 * les [mesures] les couvrent. L'erreur ajoute aux écarts de température l'écart de valeur
 * stérilisatrice (ou pasteurisatrice), compté comme l'écart de température qui l'expliquerait : ce
 * sont les degrés du palier qui décident de la sécurité et des pertes. Températures du milieu et
 * durées ne changent pas. Null si l'étape n'a pas assez de relevés ou si le procédé n'est pas calculable.
 */
fun calerSurMesures(procede: ProcedeFabrication, etapeId: String, mesures: List<MesureTemperature>): Calage? {
    val premiere = procede.etapes.indexOfFirst { it.id == etapeId }
    // Une congélation suit une autre loi : elle se règle par son temps, pas par l'inertie
    if (premiere < 0 || procede.etapes[premiere].gele) return null
    // L'inertie à régler peut être illisible : elle est remplacée
    val pret = procede.copy(etapes = procede.etapes.mapIndexed { i, e ->
        if (i < premiere) e
        else e.copy(
            inertie = e.inertie.takeIf { it.isFinite() } ?: 0.0,
            retard = e.retard.takeIf { it.isFinite() } ?: 1.0
        )
    })
    if (!pret.calculable) return null

    val etapes = pret.etapes
    val effet = etapes[premiere].effet
    val coeurAvant = ReponseThermique(procede.temperatureInitiale)
    etapes.take(premiere).forEach { parcourir(coeurAvant, it, emptyList()) }
    val entreeCalculee = coeurAvant.temperature
    val entreeMesuree = mesures.firstOrNull()?.takeIf { it.temps <= 1.0 }?.temperature

    val reglees = etapes.toMutableList()
    val changees = mutableListOf<EtapeFabrication>()
    // Le calage part de la température relevée : un écart à l'entrée vient de l'étape d'avant
    val coeur = entreeMesuree?.let { ReponseThermique(it) } ?: coeurAvant
    var debut = 0.0
    for (i in premiere..etapes.lastIndex) {
        val e = etapes[i]
        if (e.gele) break
        val fin = debut + e.dureeTotale
        val dedans = mesures.filter { it.temps > debut && it.temps <= fin + 1e-9 }
        if (dedans.size >= MESURES_MINIMUM) {
            val meilleure = meilleurReglage(coeur, e, dedans, debut, effet)
            reglees[i] = e.copy(inertie = arrondirA(meilleure.inertie, 2), retard = arrondirA(meilleure.retard, 2))
            changees += reglees[i]
        }
        if (mesures.none { it.temps > fin }) break
        parcourir(coeur, reglees[i], emptyList())
        debut = fin
    }
    if (changees.firstOrNull()?.id != etapeId) return null

    val resultat = procede.copy(etapes = reglees, mesures = mesures, etapeMesures = etapeId)
    val comparaison = comparerMesures(resultat, simulerProcede(resultat)) ?: return null
    return Calage(resultat, changees, comparaison, entreeMesuree, entreeCalculee)
}

/** Inertie et retard qui expliquent le mieux les [mesures] de l'étape [e], commencée à la minute [debut]. */
private fun meilleurReglage(
    coeur: ReponseThermique, e: EtapeFabrication, mesures: List<MesureTemperature>, debut: Double, effet: EffetThermique
): Penetration {
    val instants = mesures.map { it.temps - debut }
    val voulu = effetCumule(mesures, effet)
    return moindre { p ->
        val calculees = parcourir(coeur.copie(), e.copy(inertie = p.inertie, retard = p.retard), instants)
        val moyenne = calculees.indices.sumOf { (calculees[it] - mesures[it].temperature).pow(2) } / calculees.size
        if (voulu < EFFET_NEGLIGEABLE) moyenne
        else {
            val obtenu = effetCumule(mesures, calculees, effet)
            moyenne + (effet.z * log10(obtenu.coerceAtLeast(1e-9) / voulu)).pow(2)
        }
    }
}

/**
 * Fait vivre l'étape [e] à cet endroit du produit ; températures aux [instants] (min, croissants)
 * depuis son début.
 */
private fun parcourir(coeur: ReponseThermique, e: EtapeFabrication, instants: List<Double>): DoubleArray {
    val depart = coeur.temperature
    val pente = e.pente(depart)
    coeur.entrer(e.retard)
    val sortie = DoubleArray(instants.size)
    var t = 0.0
    fun jusqua(fin: Double) {
        if (fin <= t) return
        val milieu = if (t < e.montee) depart + pente * t else e.consigne
        if (e.inertie > 0.0) coeur.avancer(fin - t, milieu, if (t < e.montee) pente else 0.0, e.inertie, e.retard)
        else coeur.placer(if (fin < e.montee) depart + pente * fin else e.consigne)
        t = fin
    }
    instants.forEachIndexed { k, instant ->
        if (instant > e.montee) jusqua(e.montee)
        jusqua(instant)
        sortie[k] = coeur.temperature
    }
    if (t < e.montee) jusqua(e.montee)
    jusqua(e.dureeTotale)
    return sortie
}

/**
 * Minimum d'une erreur sur l'inertie (échelle logarithmique) et le retard : une grille, resserrée
 * autour du meilleur point.
 */
private fun moindre(erreur: (Penetration) -> Double): Penetration {
    var centreX = ln(10.0)
    var centreJ = 2.5
    var demiX = ln(1000.0) / 2 + 1.0
    var demiJ = 2.5
    var meilleure = Penetration(10.0, 1.0)
    var minimum = erreur(meilleure)
    repeat(9) { tour ->
        val n = if (tour == 0) 24 else 8
        for (a in -n..n) for (b in -n..n) {
            val p = Penetration(exp(centreX + demiX * a / n), (centreJ + demiJ * b / n).coerceIn(1.0, RETARD_MAX))
            val x = erreur(p)
            if (x < minimum) {
                minimum = x
                meilleure = p
            }
        }
        centreX = ln(meilleure.inertie)
        centreJ = meilleure.retard
        val resserre = if (tour == 0) 6.0 else 2.5
        demiX /= resserre
        demiJ /= resserre
    }
    return meilleure
}
