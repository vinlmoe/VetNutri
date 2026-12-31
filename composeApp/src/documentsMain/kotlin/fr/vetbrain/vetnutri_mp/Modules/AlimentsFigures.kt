package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.rationEnvelope
import kotlin.math.abs

private const val LARGEUR = 16.0

/** Un point, en cm. */
private const val POINT = 2.54 / 72

/** Au-delà, un nom d'aliment par ligne ne tient plus dans une page. */
private const val BARRES_MAX = 45

/** Au-delà, la liste des numéros prendrait plus de place que le graphique. */
private const val REPERES_MAX = 40

/** Au-delà, les pourcentages de la carte des besoins se toucheraient. */
private const val COLONNES_BESOINS = 20

/** Hauteur d'une ligne de la liste des numéros, en points. */
private const val PAS_REPERES = 10.5

/** Graphique nommé ; null s'il n'y a rien à montrer. */
internal suspend fun DonneesAliments.figure(nom: NomAliments): FigureModule? = when (nom.element) {
    ElementAliments.BARRES -> barres(MesureAliment.lire(nom.element, nom.mesures).single())
    ElementAliments.NUAGE -> MesureAliment.lire(nom.element, nom.mesures).let { (x, y) -> nuage(x, y) }
    ElementAliments.BOITES -> groupes(MesureAliment.lire(nom.element, nom.mesures)).figure()
    ElementAliments.BESOINS -> carteDesBesoins()
    else -> null
}

private val NatureAliment.couleur: Color get() = PALETTE[ordinal]

private fun NatureAliment.marquer(t: Toile, x: Double, y: Double) {
    val r = 4.0
    when (this) {
        NatureAliment.SEC -> t.rond(x, y, r, couleur, Color.White)
        NatureAliment.HUMIDE -> t.triangle(x, y, r, couleur, Color.White)
        NatureAliment.ACTUELLE -> t.carre(x, y, r, couleur, Color.White)
        NatureAliment.PROPOSEE -> t.polygone(
            listOf(x to y - r * 1.25, x + r * 1.25 to y, x to y + r * 1.25, x - r * 1.25 to y), couleur, Color.White
        )
    }
}

/** [corps] : hauteur, en points, laissée au graphique ; titre, légende et notes s'y ajoutent. */
private fun DonneesAliments.dessin(
    sousTitre: String, notes: List<String>, legende: List<Legende>, corps: Double, dessiner: Toile.(Zone) -> Unit
): FigureModule {
    val place = LARGEUR / POINT - 12
    fun hauteur(texte: String, corps: Double, gras: Boolean = false) =
        Toile.hauteurDe(Toile.couper(texte, place, corps, gras), corps)
    val haut = 6 + hauteur(analyse.nom, 11.0, true) + hauteur(sousTitre, 9.0) + 4 + if (legende.isEmpty()) 0.0 else 16.0
    val bas = 6 + if (notes.isEmpty()) 0.0 else 4 + notes.sumOf { hauteur(it, 7.5) }
    return FigureModule(LARGEUR, (haut + corps + bas) * POINT, "${analyse.nom}${deuxPoints()} $sousTitre") {
        dessiner(cadre(analyse.nom, sousTitre, notes, legende))
    }
}

/** Une seule nature : la couleur ne distingue rien, pas de légende. */
private fun legendeDesNatures(places: List<AlimentPlace>): List<Legende> =
    NatureAliment.entries.filter { n -> places.any { it.nature == n } }.takeIf { it.size > 1 }.orEmpty()
        .map { n -> Legende(translate("documents.aliments.nature.${n.cle}")) { x, y -> n.marquer(this, x, y) } }

/** Nombre de noms cités dans une note. */
private const val NOMS_CITES = 12

private suspend fun DonneesAliments.barres(m: MesureAliment): FigureModule? {
    val lus = lire(m, aliments + rations)
    val connus = lus.mapNotNull { (p, v) -> v?.let { p to it } }.sortedByDescending { it.second }
    if (connus.isEmpty()) return null
    val montres = connus.take(BARRES_MAX)
    val notes = listOfNotNull(
        noteSansDonnee(lus.filter { it.second == null }.map { it.first.nom }, NOMS_CITES),
        translate("documents.aliments.notePremiersValeurs", BARRES_MAX.toString(), connus.size.toString())
            .takeIf { connus.size > BARRES_MAX }
    ) + notes
    val pas = 12.5
    return dessin(
        m.intitule(lecture.matiereSeche), notes, legendeDesNatures(montres.map { it.first }), montres.size * pas + 16
    ) { zone ->
        val reperes = montres.maxOf { largeurDe(it.first.repere) }
        val noms = montres.map { Toile.raccourcir(it.first.nomComplet, 190.0) }
        val gauche = zone.gauche + reperes + 6 + noms.maxOf { largeurDe(it) } + 6
        val valeurs = montres.map { nombre(it.second) }
        val droite = zone.droite - valeurs.maxOf { largeurDe(it) } - 2
        val fond = zone.haut + montres.size * pas
        val graduations = graduer(0.0, maxOf(montres.maxOf { it.second }, 1e-9))
        val etendue = maxOf(graduations.last(), montres.maxOf { it.second })
        fun x(v: Double) = gauche + maxOf(0.0, v) / etendue * (droite - gauche)
        grilleVerticale(graduations, nommerGraduations(graduations), zone.haut, fond, ::x)
        montres.forEachIndexed { i, (p, v) ->
            val y = zone.haut + (i + 0.5) * pas
            texte(zone.gauche + reperes, y, p.repere, couleur = ENCRE_2, cale = Cale.DROITE)
            texte(gauche - 6, y, noms[i], cale = Cale.DROITE)
            rectangle(gauche, y - 4, x(v) - gauche, 8.0, p.nature.couleur)
            texte(x(v) + 4, y, valeurs[i])
        }
        ligne(gauche, zone.haut, gauche, fond, ENCRE_2)
    }
}

/** Aliment placé selon deux mesures. */
private class PointAliment(val place: AlimentPlace, val x: Double, val y: Double)

private suspend fun DonneesAliments.nuage(mx: MesureAliment, my: MesureAliment): FigureModule? {
    val places = aliments + rations
    val (xs, ys) = lire(mx, places).toMap() to lire(my, places).toMap()
    val points = places.mapNotNull { p -> xs[p]?.let { x -> ys[p]?.let { y -> PointAliment(p, x, y) } } }
    if (points.isEmpty()) return null
    val reperes = points.takeIf { it.size <= REPERES_MAX }?.map { it.place }.orEmpty()
    // Place, sous le graphique, des noms que désignent les numéros
    val placeReperes = if (reperes.isEmpty()) 0.0 else (reperes.size + 1) / 2 * PAS_REPERES + 8
    val seche = lecture.matiereSeche
    val zones = NatureAliment.entries.filter { it == NatureAliment.ACTUELLE || it == NatureAliment.PROPOSEE }
        .associateWith { n -> points.filter { it.place.nature == n && !it.place.donnees.isRationSum } }
        .filterValues { it.size > 1 }
    val notes = listOfNotNull(
        translate("documents.aliments.noteSomme").takeIf { points.any { it.place.donnees.isRationSum } },
        translate("documents.aliments.noteZone").takeIf { zones.isNotEmpty() },
        translate("documents.aliments.noteReperes").takeIf { reperes.isEmpty() },
        noteSansDonnee(places.filter { p -> points.none { it.place === p } }.map { it.nom }, NOMS_CITES)
    ) + notes
    return dessin(
        translate("documents.aliments.selon", my.intitule(seche), mx.intitule(seche)), notes,
        legendeDesNatures(points.map { it.place }), 260 + placeReperes
    ) { zone ->
        val bas = zone.bas - placeReperes
        val (minX, maxX) = etendue(points.map { it.x })
        val (minY, maxY) = etendue(points.map { it.y })
        val graduationsY = graduer(minY, maxY)
        val nomsY = nommerGraduations(graduationsY)
        val gauche = zone.gauche + 14 + nomsY.maxOf { largeurDe(it) } + 5
        val fond = bas - 26
        fun x(v: Double) = gauche + (v - minX) / (maxX - minX) * (zone.droite - gauche)
        fun y(v: Double) = fond - (v - minY) / (maxY - minY) * (fond - zone.haut)
        grilleHorizontale(graduationsY, nomsY, gauche, zone.droite, y = ::y)
        val graduationsX = graduer(minX, maxX)
        grilleVerticale(graduationsX, nommerGraduations(graduationsX), zone.haut, fond, ::x)
        nommerAxe(mx.intitule(seche), gauche, zone.droite, fond)
        texteVertical(zone.gauche + 5, (zone.haut + fond) / 2, my.intitule(seche))
        // Ce que l'on obtient en mêlant des rations de la consultation
        zones.forEach { (nature, siens) ->
            val bord = rationEnvelope(siens.map { it.x.toFloat() to it.y.toFloat() })
                .map { (a, b) -> x(a.toDouble()) to y(b.toDouble()) }
            if (bord.size >= 3) polygone(bord, nature.couleur.eclaircie(0.14), nature.couleur, 0.8)
            else if (bord.size == 2) ligneBrisee(bord, nature.couleur, 1.0)
        }
        val centres = points.map { x(it.x) to y(it.y) }
        points.forEachIndexed { i, p -> p.place.nature.marquer(this, centres[i].first, centres[i].second) }
        val numeros = points.map { it.place.repere }
        placer(numeros, centres, Zone(gauche, zone.haut, zone.droite + 8, fond)).forEachIndexed { i, (a, b) ->
            texte(a, b, numeros[i], cale = Cale.CENTRE)
        }
        reperes(reperes, zone.gauche, bas + 4, zone.droite + 6 - zone.gauche)
    }
}

/** Bornes d'un axe : une marge autour des valeurs, sans descendre sous zéro. */
private fun etendue(valeurs: List<Double>): Pair<Double, Double> {
    val (bas, haut) = valeurs.min() to valeurs.max()
    val marge = maxOf((haut - bas) * 0.08, abs(haut) * 0.03, 1e-6)
    return (if (bas >= 0) maxOf(0.0, bas - marge) else bas - marge) to haut + marge
}

/** Centre de chaque numéro, à côté de son point et, autant que possible, sans recouvrir un autre point ou numéro. */
private fun placer(textes: List<String>, points: List<Pair<Double, Double>>, zone: Zone): List<Pair<Double, Double>> {
    class Boite(val g: Double, val h: Double, val d: Double, val b: Double) {
        fun commun(o: Boite) = maxOf(0.0, minOf(d, o.d) - maxOf(g, o.g)) * maxOf(0.0, minOf(b, o.b) - maxOf(h, o.h))
    }
    val pris = points.mapTo(mutableListOf()) { (x, y) -> Boite(x - 4.5, y - 4.5, x + 4.5, y + 4.5) }
    return textes.indices.map { i ->
        val l = Toile.largeurDe(textes[i]) / 2
        val (x, y) = points[i]
        val (a, b) = l + 6 to 9.0
        val essais = listOf(
            a to 0.0, -a to 0.0, 0.0 to -b, 0.0 to b, a to -b * 0.7, a to b * 0.7, -a to -b * 0.7, -a to b * 0.7
        )
        essais.map { (dx, dy) ->
            val boite = Boite(x + dx - l, y + dy - 4, x + dx + l, y + dy + 4)
            val deborde = boite.g < zone.gauche || boite.d > zone.droite || boite.h < zone.haut || boite.b > zone.bas
            Triple(x + dx to y + dy, boite, (if (deborde) 100.0 else 0.0) + pris.sumOf { it.commun(boite) })
        }.minBy { it.third }.also { pris += it.second }.first
    }
}

/** À quel aliment correspond chaque numéro, sur deux colonnes. */
private fun Toile.reperes(places: List<AlimentPlace>, x: Double, y: Double, largeur: Double) {
    val rangees = (places.size + 1) / 2
    val numero = (places.maxOfOrNull { largeurDe(it.repere) } ?: return) + 5
    places.forEachIndexed { i, p ->
        val (a, b) = x + i / rangees * largeur / 2 to y + (i % rangees + 0.5) * PAS_REPERES
        texte(a + numero - 5, b, p.repere, couleur = ENCRE_2, cale = Cale.DROITE)
        texte(a + numero, b, Toile.raccourcir(p.nomComplet, largeur / 2 - numero - 8))
    }
}

/** Part d'un besoin couverte par un aliment, en trois classes. */
private enum class Couverte(val cle: String, val fond: Color) {
    TOUT("couvert", couleur(0xBFE8C6)), MOITIE("moitie", couleur(0xFBDCC6)), PEU("peu", couleur(0xF4BDBD));

    companion object {
        fun de(part: Double) = if (part >= 100) TOUT else if (part >= 50) MOITIE else PEU
    }
}

/**
 * Une ligne par nutriment du référentiel, une colonne par aliment ; le pourcentage est écrit, la couleur aide à le
 * trouver.
 */
private suspend fun DonneesAliments.carteDesBesoins(): FigureModule? {
    val montres = aliments.take(COLONNES_BESOINS)
    val (besoins, sansTeneur) = besoinsConnus(montres) ?: return null
    val rangees = (montres.size + 1) / 2
    val pas = minOf(13.0, 480.0 / besoins.size)
    val notes = notesDesBesoins() + noteDesPremiers(montres.size) + sansTeneur + notes
    val legende = Couverte.entries.map { c ->
        Legende(translate("documents.aliments.part.${c.cle}")) { x, y -> rectangle(x - 5, y - 4, 10.0, 8.0, c.fond) }
    }
    return dessin(sousTitreDesBesoins, notes, legende, 14 + besoins.size * pas + 8 + rangees * PAS_REPERES) { zone ->
        val noms = besoins.map { nomTraduitNutriment(it.nutriment) }
        val gauche = zone.gauche + noms.maxOf { largeurDe(it) } + 6
        val l = minOf(46.0, (zone.droite + 6 - gauche) / montres.size)
        val haut = zone.haut + 14
        montres.forEachIndexed { j, p ->
            texte(gauche + (j + 0.5) * l, zone.haut + 6, p.repere, gras = true, cale = Cale.CENTRE)
        }
        besoins.forEachIndexed { i, b ->
            val y = haut + i * pas
            texte(gauche - 6, y + pas / 2, noms[i], couleur = ENCRE_2, cale = Cale.DROITE)
            montres.forEachIndexed { j, p ->
                val part = part(b, p)
                if (part != null) rectangle(gauche + j * l + 0.5, y + 0.5, l - 1, pas - 1, Couverte.de(part).fond)
                val ecrit = if (part == null) ABSENT else if (part >= 1000) ">999" else nombre(part, 0)
                val corps = minOf(7.0, 7.0 * (l - 3) / largeurDe(ecrit, 7.0))
                texte(gauche + (j + 0.5) * l, y + pas / 2, ecrit, corps, cale = Cale.CENTRE)
            }
        }
        reperes(montres, zone.gauche, haut + besoins.size * pas + 6, zone.droite + 6 - zone.gauche)
    }
}
