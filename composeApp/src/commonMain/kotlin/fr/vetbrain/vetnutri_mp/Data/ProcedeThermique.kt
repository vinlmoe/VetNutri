package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlin.math.abs

// Procédé de fabrication d'un aliment : étapes, procédés proposés et bilan de matière. Calcul pur, sans matière
// première (voir [FabricantAliment]) ; les températures sont dans [ProfilThermique], les pertes dans
// [CinetiqueNutriment]. Modèle et sources : docs/FABRICATION_ALIMENT_COMPLET.tex.

/** Nature d'une étape : ce qu'elle peut faire à l'eau et au produit. */
enum class TypeEtape(
    /** L'étape peut apporter de l'eau (eau de recette, vapeur). */
    val ajouteEau: Boolean = false,
    /** L'étape peut évaporer de l'eau. */
    val retireEau: Boolean = false,
    /** Cisaillement et pression : perte propre à l'extrusion en plus de la chaleur. */
    val cisaillement: Boolean = false,
    /** Passage en filière d'une presse à granulés : sa perte propre en plus de la chaleur. */
    val presse: Boolean = false
) {
    MELANGE(ajouteEau = true),
    PRECONDITIONNEMENT(ajouteEau = true),
    CUISSON(ajouteEau = true, retireEau = true),
    /** À la filière, la détente change une part de l'eau en vapeur : la sortie est plus sèche que le fourreau. */
    EXTRUSION(ajouteEau = true, retireEau = true, cisaillement = true),
    PRESSAGE(presse = true),
    SECHAGE(retireEau = true),
    ENROBAGE,
    EMBOITAGE,
    STERILISATION,
    PASTEURISATION,
    /** L'air qui refroidit des granulés ou des croquettes chaudes les sèche aussi. */
    REFROIDISSEMENT(retireEau = true),
    CONGELATION,
    CONDITIONNEMENT
}

/**
 * Une étape. Le milieu (vapeur, air, eau) va en ligne droite de la température du produit à
 * [consigne] en [montee] minutes, puis y reste [duree] minutes. Le produit le suit avec un retard
 * du premier ordre, de constante de temps [inertie] (0 : il est à la température du milieu).
 *
 * [retard] est le facteur de retard j des conserveurs (jh au chauffage, jc au refroidissement) ;
 * fh = [inertie] × ln 10. À 1, tout le produit est à la même température. Au-delà, le produit se
 * chauffe par conduction : le cœur ne part qu'après un délai et les bords sont plus chauds que lui.
 */
data class EtapeFabrication(
    val id: String = genUUID(),
    val type: TypeEtape,
    /** Nom donné par l'utilisateur ; vide : le nom du type. */
    val nom: String = "",
    /** Température du milieu (°C). */
    val consigne: Double,
    /** Durée de montée ou de descente du milieu (min). */
    val montee: Double = 0.0,
    /** Durée du palier (min). */
    val duree: Double,
    /** Constante de temps du produit (min). */
    val inertie: Double = 0.0,
    /** Humidité visée en sortie (%) ; null : l'étape ne change pas l'eau. */
    val humiditeSortie: Double? = null,
    /** Facteur de retard du cœur ; 1 : produit homogène. */
    val retard: Double = 1.0,
    /**
     * Congélation : minutes pour que le cœur aille de sa température d'entrée à [cibleCongelation],
     * dans un milieu déjà à [consigne] ; null : estimé d'après l'inertie.
     */
    val tempsCongelation: Double? = null
) {
    val dureeTotale: Double
        get() = montee + duree

    /** L'étape gèle le produit : le cœur attend que son eau soit prise en glace. */
    val gele: Boolean
        get() = type == TypeEtape.CONGELATION && consigne <= MILIEU_CONGELATION_MAX

    /** Changement du milieu (°C/min) pendant la montée, pour un produit entré à [depart] °C. */
    internal fun pente(depart: Double): Double = if (montee > 0.0) (consigne - depart) / montee else 0.0
}

/** Suite d'étapes, avec les températures relevées à l'atelier pour la vérifier. */
data class ProcedeFabrication(
    /** Température des matières premières à l'entrée (°C). */
    val temperatureInitiale: Double = 20.0,
    val etapes: List<EtapeFabrication> = emptyList(),
    /** Températures relevées au cœur, comptées du début de l'étape [etapeMesures]. */
    val mesures: List<MesureTemperature> = emptyList(),
    val etapeMesures: String? = null
) {
    /** Températures et durées se calculent : une saisie incomplète ou aberrante l'empêche. */
    val calculable: Boolean
        get() = temperatureInitiale.isFinite() && etapes.sontValables()
}

/** Le procédé comporte une étape de ce type. */
internal fun List<EtapeFabrication>.contient(type: TypeEtape): Boolean = any { it.type == type }

/** Aucune étape n'a d'[erreursEtape]. */
internal fun List<EtapeFabrication>.sontValables(): Boolean = all { erreursEtape(it).isEmpty() }

/** Ce qui rend une étape incalculable. */
enum class ErreurEtape { CONSIGNE, DUREE, INERTIE, RETARD, HUMIDITE, CONGELATION }

/** Facteur de retard le plus grand accepté : une boîte pleine reste près de 2. */
const val RETARD_MAX = 5.0

/** Durée (min) la plus longue acceptée pour une étape. */
private const val DUREE_MAX = 100_000.0

/** Valeurs de [e] absentes ou hors des limites acceptées ; vide : l'étape est valable. */
fun erreursEtape(e: EtapeFabrication): List<ErreurEtape> = buildList {
    if (e.consigne !in -60.0..300.0) add(ErreurEtape.CONSIGNE)
    if (e.montee !in 0.0..DUREE_MAX || e.duree !in 0.0..DUREE_MAX || e.dureeTotale <= 0.0 || e.dureeTotale > DUREE_MAX)
        add(ErreurEtape.DUREE)
    if (e.inertie !in 0.0..10_000.0) add(ErreurEtape.INERTIE)
    if (e.retard !in 1.0..RETARD_MAX) add(ErreurEtape.RETARD)
    if (e.humiditeSortie != null && e.humiditeSortie !in 0.0..95.0) add(ErreurEtape.HUMIDITE)
    val gel = e.tempsCongelation
    if (e.type == TypeEtape.CONGELATION && gel != null && (gel !in 0.0..DUREE_MAX || gel == 0.0))
        add(ErreurEtape.CONGELATION)
}

/** Procédés proposés au départ ; chaque étape se modifie ensuite. */
enum class ProcedeType { CROQUETTES, HUMIDE, PASTEURISE, GRANULES }

/** Étapes courantes d'un procédé ; chaque appel leur donne de nouveaux identifiants. */
fun procedeType(type: ProcedeType): ProcedeFabrication {
    fun etape(
        t: TypeEtape, consigne: Double, montee: Double, duree: Double, inertie: Double,
        humidite: Double? = null, retard: Double = 1.0
    ) = EtapeFabrication(
        type = t, consigne = consigne, montee = montee, duree = duree, inertie = inertie,
        humiditeSortie = humidite, retard = retard
    )
    return when (type) {
        ProcedeType.CROQUETTES -> ProcedeFabrication(20.0, listOf(
            etape(TypeEtape.MELANGE, 25.0, 0.0, 10.0, 3.0),
            etape(TypeEtape.PRECONDITIONNEMENT, 90.0, 0.0, 3.0, 0.8, 25.0),
            // 25 à 31 % d'eau dans le fourreau ; la détente à la filière en change une part en vapeur
            etape(TypeEtape.EXTRUSION, 130.0, 0.2, 0.5, 0.1, 20.0),
            // Température du produit : l'air est plus chaud, l'évaporation refroidit le produit
            etape(TypeEtape.SECHAGE, 95.0, 0.0, 25.0, 3.0, 8.0),
            etape(TypeEtape.ENROBAGE, 50.0, 0.0, 5.0, 5.0),
            etape(TypeEtape.REFROIDISSEMENT, 22.0, 0.0, 15.0, 4.0),
            etape(TypeEtape.CONDITIONNEMENT, 20.0, 0.0, 10.0, 10.0)
        ))
        ProcedeType.HUMIDE -> ProcedeFabrication(4.0, listOf(
            etape(TypeEtape.MELANGE, 10.0, 0.0, 15.0, 10.0, 78.0),
            etape(TypeEtape.CUISSON, 80.0, 5.0, 10.0, 4.0),
            etape(TypeEtape.EMBOITAGE, 60.0, 0.0, 10.0, 25.0),
            // Boîte de 400 g (72 × 104 mm) chauffée par conduction dans la vapeur, refroidie dans l'eau
            etape(TypeEtape.STERILISATION, 121.0, 12.0, 70.0, 19.6, retard = 1.95),
            etape(TypeEtape.REFROIDISSEMENT, 20.0, 5.0, 60.0, 26.1, retard = 1.9),
            etape(TypeEtape.CONDITIONNEMENT, 20.0, 0.0, 20.0, 30.0)
        ))
        ProcedeType.PASTEURISE -> ProcedeFabrication(4.0, listOf(
            etape(TypeEtape.MELANGE, 10.0, 0.0, 15.0, 10.0, 70.0),
            etape(TypeEtape.EMBOITAGE, 10.0, 0.0, 10.0, 20.0),
            // Boudin de 60 mm de diamètre, dans l'eau chaude puis glacée
            etape(TypeEtape.PASTEURISATION, 85.0, 5.0, 60.0, 22.6, retard = 1.55),
            etape(TypeEtape.REFROIDISSEMENT, 2.0, 5.0, 90.0, 23.9, retard = 1.55),
            etape(TypeEtape.CONDITIONNEMENT, 4.0, 0.0, 15.0, 30.0)
        ))
        ProcedeType.GRANULES -> ProcedeFabrication(20.0, listOf(
            etape(TypeEtape.MELANGE, 20.0, 0.0, 8.0, 5.0),
            etape(TypeEtape.PRECONDITIONNEMENT, 75.0, 0.0, 1.0, 0.3, 15.5),
            etape(TypeEtape.PRESSAGE, 85.0, 0.0, 0.3, 0.1),
            // L'air du refroidisseur emporte l'eau apportée par la vapeur
            etape(TypeEtape.REFROIDISSEMENT, 22.0, 0.0, 10.0, 3.0, 12.0),
            etape(TypeEtape.CONDITIONNEMENT, 20.0, 0.0, 10.0, 10.0)
        ))
    }
}

/** Une matière première qui entre dans une étape (kg, dont eau). */
data class EntreeMatiere(val id: String, val nom: String, val masse: Double, val eau: Double)

/** Flux d'une étape, en kg pour la masse du lot. */
data class BilanMatiere(
    val etape: Int,
    val entrees: List<EntreeMatiere>,
    val eauAjoutee: Double,
    val eauRetiree: Double,
    /** Masse en sortie d'étape. */
    val masse: Double,
    /** Humidité en sortie d'étape (%). */
    val humidite: Double,
    /** L'humidité visée ne peut pas être atteinte par ce type d'étape. */
    val humiditeHorsPortee: Boolean = false
) {
    /** Humidité (%) avant que l'eau retirée ne s'évapore : celle du fourreau d'une extrudeuse. */
    val humiditeAvantEvaporation: Double
        get() = (masse + eauRetiree).let { if (it > 0.0) 100.0 * (masse * humidite / 100.0 + eauRetiree) / it else 0.0 }
}

/**
 * Masse et humidité à la sortie de chaque étape, par conservation de la matière sèche. Une
 * extrudeuse n'évapore pas plus que ne le permet la chaleur du produit.
 * [entrees] : matières incorporées à chaque étape.
 */
fun bilanMatiere(etapes: List<EtapeFabrication>, entrees: List<List<EntreeMatiere>>): List<BilanMatiere> {
    var masse = 0.0
    var eau = 0.0
    return etapes.mapIndexed { i, e ->
        val arrivees = entrees.getOrElse(i) { emptyList() }
        masse += arrivees.sumOf { it.masse }
        eau += arrivees.sumOf { it.eau }
        var ajoutee = 0.0
        var retiree = 0.0
        var horsPortee = false
        val cible = e.humiditeSortie
        if (cible != null && masse > 0.0) {
            val seche = masse - eau
            val delta = seche * cible / (100.0 - cible) - eau
            when {
                delta > 0.0 && e.type.ajouteEau -> ajoutee = delta
                delta < 0.0 && e.type == TypeEtape.EXTRUSION -> {
                    // À la filière, seule la chaleur du produit évapore l'eau
                    retiree = minOf(-delta, masse * partEvaporableALaFiliere(e.consigne, 100.0 * eau / masse))
                    horsPortee = -delta - retiree > 1e-6 * masse
                }
                delta < 0.0 && e.type.retireEau -> retiree = -delta
                abs(delta) > 1e-6 * masse -> horsPortee = true
            }
            eau += ajoutee - retiree
            masse += ajoutee - retiree
        }
        BilanMatiere(i, arrivees, ajoutee, retiree, masse, if (masse > 0.0) 100.0 * eau / masse else 0.0, horsPortee)
    }
}
