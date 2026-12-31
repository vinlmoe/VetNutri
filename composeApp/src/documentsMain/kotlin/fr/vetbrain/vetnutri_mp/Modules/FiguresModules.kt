package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.COEFFICIENTS_ENERGIE
import fr.vetbrain.vetnutri_mp.Data.determinerCategorieNutriment
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.obtenirTitreCategorie
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Graph
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.JOURS_PAR_MOIS
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** Graphiques d'une consultation : nom dans un document, et clé de son libellé. */
internal enum class NomFigure(val cle: String, val parRation: Boolean = false, val aChoix: Boolean = false) {
    POIDS("poids", aChoix = true), COUVERTURE("couverture", true, true), ENERGIE("energie"), ORIGINE("origine"),
    CONTRIBUTIONS("contributions", true, true), EVOLUTION("evolution", aChoix = true);

    val libelle: String get() = translate("documents.figure.$cle")
}

/** Largeur des figures, en cm. */
private const val LARGEUR = 16.0

/** Centile de la médiane, tracée plus épaisse. */
private const val MEDIANE = "50"

/**
 * Graphique nommé (« poids », « poids.cone », « ration2.couverture.CAL+PHOS », « evolution.besoin ») ; null s'il n'y a
 * rien à montrer (aucune pesée, aucune analyse). [historique] : dossiers de toutes les consultations de l'animal.
 */
internal suspend fun DossierConsultation.figure(
    texte: String, historique: suspend () -> List<DossierConsultation>
): FigureModule? {
    val nom = NomElement.lire(texte)
    val figure = NomFigure.entries.firstOrNull { it.cle == nom?.nom && (nom.choix == null || it.aChoix) }
        ?: throw ErreurModule(
            translate(
                "documents.erreur.figureInconnue", texte,
                NomFigure.entries.joinToString(", ") { if (it == NomFigure.EVOLUTION) "evolution.besoin" else it.cle }
            )
        )
    val i = rang(nom?.ration)
    val choix = nom?.choix
    val nutriments = if (figure == NomFigure.EVOLUTION || figure == NomFigure.POIDS) null
    else choix?.let { nutrimentsChoisis(it) }
    return when (figure) {
        NomFigure.POIDS -> figurePoids(ReglagePoids.lire(choix))
        NomFigure.COUVERTURE -> i?.let { figureCouverture(it, nutriments) }
        NomFigure.ENERGIE -> figureEnergie()
        NomFigure.ORIGINE -> figureOrigine()
        NomFigure.CONTRIBUTIONS -> i?.let { figureContributions(it, nutriments) }
        NomFigure.EVOLUTION -> figureEvolution(
            choix ?: throw ErreurModule(translate("documents.erreur.evolutionSansValeur")), historique()
        )
    }
}

/** « CAL+PHOS » : nutriments, quelle que soit la casse. */
internal fun nutrimentsChoisis(choix: String): List<Nutrient> {
    val connus = tousLesNutriments()
    return choix.split('+').map { it.trim() }.filter { it.isNotEmpty() }.map { demande ->
        connus.firstOrNull { it.label.equals(demande, ignoreCase = true) }
            ?: throw ErreurModule(
                translate("documents.erreur.nutrimentInconnu", demande) + suggestion(demande, connus.map { it.label })
            )
    }
}

/** À la place d'une figure sans données : le document garde sa mise en page et dit ce qui manque. */
internal fun figureVide(): FigureModule = FigureModule(LARGEUR, 3.0, translate("documents.figure.sansDonnees")) {
    texte(largeur / 2, hauteur / 2, translate("documents.figure.sansDonnees"), 10.0, ENCRE_2, cale = Cale.CENTRE)
}

/** Point d'une courbe. [texte] : sa valeur écrite ; [minimum] : la vraie valeur est au moins celle-là. */
internal class PointCourbe(val date: LocalDate, val valeur: Double, val texte: String, val minimum: Boolean = false)

/** Point de ce qui est dessiné sous la courbe. */
internal class PointFond(val date: LocalDate, val valeur: Double)

/** Courbe de référence, nommée à son bout. */
internal class LigneFond(val centile: String, val points: List<PointFond>)

/**
 * Ce qui est dessiné sous une courbe : cône ([aplat] et ses [bords]), courbes de référence ([lignes]). [naissance] :
 * axe en âge.
 */
internal class FondCourbe(
    val legende: List<Legende> = emptyList(),
    val notes: List<String> = emptyList(),
    val aplat: List<PointFond> = emptyList(),
    val couleur: Color = PALETTE[1],
    val bords: List<List<PointFond>> = emptyList(),
    val lignes: List<LigneFond> = emptyList(),
    val naissance: LocalDate? = null
) {
    val points: List<PointFond> = aplat + lignes.flatMap { it.points }
}

private fun DossierConsultation.figureEvolution(cle: String, historique: List<DossierConsultation>): FigureModule? {
    val suivi = historique.map { it to it.valeurs() }
    // Une consultation sans ration n'a pas toutes les clés
    val valeurs = suivi.mapNotNull { (d, v) -> v.nommee(cle)?.let { d.consultation.date to it } }
    if (valeurs.isEmpty()) {
        val connues = suivi.flatMap { it.second }.map { it.cle }.distinct()
        throw ErreurModule(translate("documents.erreur.valeurInconnue", cle) + suggestion(cle, connues))
    }
    val unite = valeurs.firstNotNullOfOrNull { it.second.unite.takeIf { u -> u.isNotEmpty() } }
    val points = valeurs.mapNotNull { (date, v) ->
        if (date == null || v.valeur == null) return@mapNotNull null
        val texte = v.texte.orEmpty()
        // L'unité est sur l'axe
        val sansUnite = if (unite == null) texte else texte.removeSuffix(unite).trimEnd()
        PointCourbe(date, v.valeur, sansUnite, texte.startsWith("≥"))
    }.sortedBy { it.date }
    if (points.isEmpty()) return null
    val description = valeurs.first().second.description
    val uniteAxe = unite?.removeSuffix("/1000 kcal").orEmpty()
    val axe = if (uniteAxe.isEmpty()) description else "$description ($uniteAxe)"
    return courbe(points, "$description, ${animal.nom}", axe, null)
}

/** Une valeur au fil du temps, avec un repère horizontal facultatif (sa hauteur et son nom). */
internal fun courbe(
    points: List<PointCourbe>, titre: String, axe: String, repere: Pair<Double, String>?,
    fond: FondCourbe = FondCourbe()
): FigureModule = FigureModule(
    LARGEUR, if (fond.lignes.isNotEmpty()) 10.5 else if (fond.points.isNotEmpty()) 9.0 else 8.0, titre
) {
    val cercleVide = translate("documents.figure.cercleVide").takeIf { points.any { it.minimum } }
    val zone = cadre(titre, notes = fond.notes + listOfNotNull(cercleVide), legende = fond.legende)
    val hauteurs = points.map { it.valeur } + fond.points.map { it.valeur } + listOfNotNull(repere?.first)
    var bas = hauteurs.min()
    var haut = hauteurs.max()
    // Une seule valeur, ou des valeurs presque égales : l'axe ne grossit pas un écart sans portée
    if (points.maxOf { it.valeur } - points.minOf { it.valeur } < 0.05 * points.maxOf { abs(it.valeur) }) {
        val moyenne = points.map { it.valeur }.average()
        bas = minOf(bas, moyenne * 0.9)
        haut = maxOf(haut, moyenne * 1.1)
    }
    if (haut <= bas) haut = bas + 1
    val etendue = haut - if (fond.lignes.isEmpty()) bas else 0.0
    // Le premier texte est à l'opposé de la courbe : dessous si elle monte
    val dessous = points.size > 1 && points[1].valeur > points.first().valeur
    // Avec des courbes de croissance, l'axe part de zéro
    if (fond.lignes.isNotEmpty()) bas = 0.0
    else bas -= etendue * if (dessous) 0.14 else 0.08
    haut += etendue * if (fond.lignes.isEmpty()) 0.15 else 0.04
    val graduations = graduer(bas, haut)
    val noms = nommerGraduations(graduations)
    val gauche = zone.gauche + 14 + noms.maxOf { largeurDe(it) } + 5
    val sol = zone.bas - if (fond.naissance == null) 14 else 26
    fun y(v: Double) = sol - (v - bas) / (haut - bas) * (sol - zone.haut)
    // Et celui des âges, de la naissance
    val dates = points.map { it.date } + fond.points.map { it.date } + listOfNotNull(fond.naissance)
    val (debut, fin) = dates.min() to dates.max()
    val jours = maxOf(1, debut.daysUntil(fin))
    val margeGauche =
        if (points.first().date == debut) maxOf(12.0, largeurDe(points.first().texte, 8.5) / 2 + 4) else 0.0
    // Place, à droite, pour ce qui est écrit au bout des courbes
    val margeDroite = listOfNotNull(
        margeGauche.takeIf { points.size == 1 && fond.points.isEmpty() }, 6.0,
        points.takeIf { it.size > 1 && it.last().date.daysUntil(fin) < jours / 12 }
            ?.let { largeurDe(it.last().texte, 8.5) + 10 },
        fond.lignes.takeIf { l -> l.isNotEmpty() && l.first().points.last().date == fin }
            ?.maxOf { largeurDe(centileEcrit(it.centile), 7.0) + 6 }
    ).max()
    fun x(d: LocalDate): Double = if (debut == fin) (gauche + zone.droite) / 2
    else gauche + margeGauche + debut.daysUntil(d) * (zone.droite - margeDroite - gauche - margeGauche) / jours
    fun List<PointFond>.places() = map { x(it.date) to y(it.valeur) }

    /** Texte sur fond blanc : aucune courbe ne le traverse. */
    fun nommer(x: Double, y: Double, nom: String, corps: Double, couleur: Color = ENCRE, gras: Boolean = false) {
        rectangle(x - 2, y - corps * 0.6, largeurDe(nom, corps, gras) + 4, corps * 1.2, Color.White)
        texte(x, y, nom, corps, couleur, gras)
    }

    if (fond.aplat.isNotEmpty()) polygone(fond.aplat.places(), fond.couleur.eclaircie(0.2))
    texteVertical(zone.gauche + 5, (zone.haut + sol) / 2, axe)
    grilleHorizontale(graduations, noms, gauche, zone.droite, y = ::y)
    val reperes = (fond.naissance?.let { reperesAges(it, debut, fin) } ?: reperesDates(debut, fin))
        .map { (date, nom) -> x(date) to nom }
        .filter { (x, nom) -> x >= gauche && x + largeurDe(nom) / 2 <= zone.droite + 8 }
    nommerSansToucher(reperes, sol + 9, ecart = 8.0) { ligne(it, sol, it, sol + 3, ENCRE_2) }
    fond.naissance?.let {
        val unite = if (ageEnAnnees(it, fin)) Graph.AXIS_AGE_YEARS else Graph.AXIS_AGE_MONTHS
        texte((gauche + zone.droite) / 2, sol + 21, translate(unite), 8.5, ENCRE_2, cale = Cale.CENTRE)
    }
    if (repere != null) ligne(gauche, y(repere.first), zone.droite, y(repere.first), ENCRE_2, 0.8, tirets = true)
    fond.lignes.forEach { l -> ligneBrisee(l.points.places(), AUTRES, if (l.centile == MEDIANE) 1.3 else 0.5) }
    // La médiane, puis les centiles du bord vers le milieu : un nom qui en toucherait un autre n'est pas écrit
    val ecrits = mutableListOf<Double>()
    fond.lignes.sortedByDescending { l ->
        if (l.centile == MEDIANE) 100.0 else abs(l.centile.toDouble() - 50)
    }.forEach { l ->
        val (bout, hauteur) = l.points.last().let { x(it.date) to y(it.valeur) }
        if (ecrits.any { abs(it - hauteur) < 7.5 }) return@forEach
        ecrits += hauteur
        nommer(bout + 3, hauteur, centileEcrit(l.centile), 7.0, ENCRE_2, l.centile == MEDIANE)
    }
    fond.bords.forEach { ligneBrisee(it.places(), fond.couleur, 0.9) }
    repere?.let { (hauteur, nom) -> nommer(gauche + 4, y(hauteur) - 8, nom, 8.0, ENCRE_2) }
    points.first().let {
        nommer(x(it.date) - largeurDe(it.texte, 8.5) / 2, y(it.valeur) + if (dessous) 12 else -12, it.texte, 8.5)
    }
    if (points.size > 1) points.last().let { nommer(x(it.date) + 8, y(it.valeur), it.texte, 8.5) }
    if (points.size > 1) ligneBrisee(points.map { x(it.date) to y(it.valeur) }, PALETTE[0], 1.7)
    // Des dizaines de points se couvriraient et cacheraient la ligne : ils rétrécissent, sauf les deux bouts
    val ecart = (zone.droite - gauche) / points.size
    points.forEachIndexed { i, p ->
        when {
            ecart < 9 && i in 1 until points.lastIndex -> {
                val aplat = if (p.minimum) Color.White else PALETTE[0]
                rond(x(p.date), y(p.valeur), maxOf(1.1, ecart * 0.35), aplat, PALETTE[0], 0.6)
            }
            p.minimum -> rond(x(p.date), y(p.valeur), 3.4, Color.White, PALETTE[0], 1.4)
            else -> rond(x(p.date), y(p.valeur), 4.2, PALETTE[0], Color.White, 1.2)
        }
    }
}

private fun ageEnAnnees(naissance: LocalDate, fin: LocalDate): Boolean =
    naissance.daysUntil(fin) > 24.5 * JOURS_PAR_MOIS

/** Âges ronds, en mois jusqu'à deux ans, puis en années. */
private fun reperesAges(naissance: LocalDate, debut: LocalDate, fin: LocalDate): List<Pair<LocalDate, String>> {
    val unite = if (ageEnAnnees(naissance, fin)) 365.25 else JOURS_PAR_MOIS
    val (de, a) = naissance.daysUntil(debut) / unite to naissance.daysUntil(fin) / unite
    val pas = listOf(1, 2, 3, 6, 12).firstOrNull { (a - de) / it <= 12 } ?: 24
    return (ceil(de / pas).toInt()..(a / pas + 0.02).toInt()).map {
        naissance.plus((it * pas * unite).roundToInt(), DateTimeUnit.DAY) to (it * pas).toString()
    }
}

/** Débuts de mois (ou d'année), au plus six ; sur moins de deux mois, les jours. */
private fun reperesDates(debut: LocalDate, fin: LocalDate): List<Pair<LocalDate, String>> {
    val jours = debut.daysUntil(fin)
    if (jours == 0) return listOf(debut to dateCourte(debut))
    if (jours < 62) {
        val pas = listOf(1, 2, 7, 14, 21).firstOrNull { jours / it <= 5 } ?: 21
        return (0..jours step pas).map { debut.plus(it, DateTimeUnit.DAY) }.map { it to dateCourte(it) }
    }
    val mois = jours / 30.4
    val pas = listOf(1, 2, 3, 6, 12, 24, 36, 60, 120).firstOrNull { mois / it <= 6 } ?: 240
    var date = LocalDate(debut.year, 1, 1)
    return buildList {
        while (date <= fin) {
            if (date >= debut) add(date to if (pas >= 12) date.year.toString() else moisCourt(date))
            date = date.plus(pas, DateTimeUnit.MONTH)
        }
        if (isEmpty()) add(debut to moisCourt(debut))
    }
}

/** Respect des seuils d'un apport : une couleur, et une forme pour qui ne la distingue pas. */
private enum class EtatSeuil(val cle: String, val couleur: Color) {
    CONFORME("conforme", couleur(0x0AAC23)),
    OPTIMUM("horsOptimum", couleur(0xF18A59)),
    MINMAX("horsMinMax", couleur(0xDC3C3D));

    fun marquer(t: Toile, x: Double, y: Double) = when (this) {
        CONFORME -> t.rond(x, y, 3.9, couleur, Color.White)
        OPTIMUM -> t.triangle(x, y, 3.9, couleur, Color.White)
        MINMAX -> t.carre(x, y, 3.9, couleur, Color.White)
    }
}

/**
 * Apport [pct] et bande conseillée ([debut] à [fin]), en % du seuil bas, ou du seuil haut s'il est seul. [etat] null :
 * l'apport connu n'est qu'un minimum.
 */
private class LigneCouverture(
    val l: LigneAnalyse, val nom: String, val pct: Double, val debut: Double, val fin: Double, val etat: EtatSeuil?
)

/** Bande conseillée : du seuil bas au seuil haut les plus exigeants ; null sans seuil positif. */
private fun couverture(l: LigneAnalyse): LigneCouverture? {
    val bas = listOfNotNull(l.min, l.optimin, l.maladieMin).maxOrNull()?.takeIf { it > 0 }
    val haut = listOfNotNull(l.max, l.optimax, l.maladieMax).minOrNull()
    val base = (bas ?: haut)?.takeIf { it > 0 } ?: return null
    return LigneCouverture(
        l, nomTraduitNutriment(l.nutriment) + if (bas == null) " *" else "", l.valeur / base * 100,
        debut = if (bas == null) 0.0 else 100.0,
        fin = if (haut == null) Double.POSITIVE_INFINITY else haut / base * 100,
        etat = when {
            l.incomplet -> null
            !l.carence && !l.exces -> EtatSeuil.CONFORME
            l.critique == true -> EtatSeuil.MINMAX
            else -> EtatSeuil.OPTIMUM
        }
    )
}

private fun DossierConsultation.figureCouverture(i: Int, choix: List<Nutrient>?): FigureModule? {
    val a = analyses.getOrNull(i) ?: return null
    val voulus = a.lignes.filter {
        it.nutriment != NutrientMain.ENERGIE && (it.pctBas != null || it.pctHaut != null) &&
            (choix == null || it.nutriment in choix)
    }
    val (connus, vides) = voulus.partition { !it.sansDonnee && it.valeur > 0 }
    val lignes = connus.mapNotNull { couverture(it) }.ifEmpty { return null }
    val groupes = lignes.groupBy { obtenirTitreCategorie(determinerCategorieNutriment(it.l.nutriment)) }
    val min = maxOf(10.0, minOf(50.0, lignes.minOf { it.pct }) / 1.3)
    val max = minOf(3000.0, maxOf(200.0, lignes.maxOf { it.pct }) * 1.3)
    // Maximum d'une maladie sous l'optimum du référentiel général
    val incompatibles = lignes.filter { it.fin < it.debut }.map { nomTraduitNutriment(it.l.nutriment) }
    val notes = listOfNotNull(
        translate("documents.figure.couverture.noteBande"),
        translate("documents.figure.couverture.noteCercle").takeIf { lignes.any { it.etat == null } },
        translate("documents.figure.couverture.noteBord").takeIf { lignes.any { it.pct < min || it.pct > max } },
        translate("documents.figure.couverture.noteMaladie", incompatibles.joinToString(", "))
            .takeIf { incompatibles.isNotEmpty() },
        noteSansDonnee(vides.map { nomTraduitNutriment(it.nutriment) })
    )
    val titre = translate("documents.figure.couverture.titre")
    val hauteur = minOf(24.0, 5.5 + 0.42 * lignes.size + 0.12 * groupes.size)
    return FigureModule(LARGEUR, hauteur, "$titre, ${animal.nom}") {
        val zone = cadre(
            titre,
            listOfNotNull(translate("documents.figure.ration", rations[i].name), a.reference?.nom).joinToString(", "),
            notes, EtatSeuil.entries.map { e ->
                Legende(translate("documents.figure.couverture.${e.cle}")) { x, y -> e.marquer(this, x, y) }
            }
        )
        val placeCategorie = minOf(95.0, groupes.keys.maxOf { largeurDe(it, 8.0, true) })
        val gauche = zone.gauche + placeCategorie + 8 + lignes.maxOf { largeurDe(it.nom) } + 5
        val fond = zone.bas - 25
        val ecart = 4.0
        val pas = (fond - zone.haut - ecart * (groupes.size - 1)) / lignes.size
        val etendue = log10(max) - log10(min)
        fun x(p: Double) =
            gauche + (log10(p.coerceIn(min, max)) - log10(min)) / etendue * (zone.droite - 6 - gauche) + 3
        val graduations = listOf(10.0, 25.0, 50.0, 100.0, 200.0, 400.0, 800.0, 1600.0, 3000.0).filter { it in min..max }
        graduations.forEach { ligne(x(it), zone.haut, x(it), fond, GRILLE) }
        nommerSansToucher(graduations.map { x(it) to pour100(it) }, fond + 8, ecart = 4.0)
        nommerAxe(translate("documents.figure.couverture.axe"), gauche, zone.droite, fond)
        var y = zone.haut
        val positions = mutableListOf<Pair<LigneCouverture, Double>>()
        groupes.forEach { (categorie, membres) ->
            texte(zone.gauche, y + pas / 2, Toile.couper(categorie, placeCategorie + 1, 8.0, true), 8.0, gras = true)
            membres.forEach { m ->
                positions += m to y + pas / 2
                y += pas
            }
            y += ecart
        }
        positions.forEach { (m, centre) ->
            texte(gauche - 5, centre, m.nom, couleur = ENCRE_2, cale = Cale.DROITE)
            val (de, vers) = minOf(m.debut, m.fin) to maxOf(m.debut, m.fin)
            rectangle(x(de), centre - 3.6, x(vers) - x(de), 7.2, BANDE)
        }
        ligne(x(100.0), zone.haut, x(100.0), fond, ENCRE_2, 0.8, tirets = true)
        positions.forEach { (m, centre) ->
            m.etat?.marquer(this, x(m.pct), centre) ?: rond(x(m.pct), centre, 3.2, Color.White, ENCRE_2, 1.2)
        }
    }
}

private fun DossierConsultation.figureEnergie(): FigureModule? {
    val bilans = analyses.mapNotNull { a -> a.bilan.couverture?.let { a to it } }.ifEmpty { return null }
    val titre = translate("documents.figure.energie.titre")
    return FigureModule(LARGEUR, 3.2 + 1.3 * bilans.size, "$titre, ${animal.nom}") {
        val zone = cadre(titre, translate("documents.figure.energie.sousTitre"))
        val noms = bilans.map { (a, _) -> Toile.couper(a.ration.name, 150.0, 8.5) }
        val details = bilans.map { (a, _) ->
            translate("documents.figure.energie.detail", nombre(a.bilan.apport, 0), ou(a.bilan.besoin, 0))
        }
        val gauche = zone.gauche + maxOf(noms.maxOf { largeurDe(it, 8.5) }, details.maxOf { largeurDe(it) }) + 7
        val fond = zone.bas - 25
        val plusGrand = bilans.maxOf { it.second }
        val max = maxOf(125.0, plusGrand * 1.15)
        fun x(p: Double) = gauche + p / max * (zone.droite - gauche)
        val graduations = graduer(0.0, max, if (plusGrand > 200) 6 else 5)
        grilleVerticale(graduations, graduations.map { pour100(it) }, zone.haut, fond, ::x)
        nommerAxe(translate("documents.figure.energie.axe"), gauche, zone.droite, fond)
        val pas = (fond - zone.haut) / bilans.size
        bilans.forEachIndexed { i, (_, couverture) ->
            val centre = zone.haut + pas * (i + 0.5)
            val h = Toile.hauteurDe(noms[i], 8.5) + 10
            texte(gauche - 7, centre - h / 2 + 5.3, noms[i], 8.5, cale = Cale.DROITE)
            texte(gauche - 7, centre + h / 2 - 5, details[i], couleur = ENCRE_2, cale = Cale.DROITE)
            rectangle(gauche, centre - pas * 0.225, x(couverture) - gauche, pas * 0.45, PALETTE[0])
            val dedans = couverture > 20
            if (dedans) texte(x(couverture) - 5, centre, pour100(couverture), 9.0, Color.White, true, Cale.DROITE)
            else texte(x(couverture) + 5, centre, pour100(couverture), 9.0, ENCRE, true)
        }
        ligne(x(100.0), zone.haut, x(100.0), fond, ENCRE_2, 0.9, tirets = true)
    }
}

/** Part des protéines, des lipides et des glucides dans l'énergie de chaque ration. */
private fun DossierConsultation.figureOrigine(): FigureModule? {
    val barres = analyses.mapNotNull { a ->
        val parts = a.origineEnergie.associate { it.nutriment to it.pourcentage }
        if (parts.isEmpty()) null
        else Barre(a.ration.name, COEFFICIENTS_ENERGIE.map { parts[it.nutriment] ?: 0.0 })
    }
    if (barres.isEmpty()) return null
    val titre = translate("documents.figure.origine.titre")
    val series = listOf("proteines", "lipides", "glucides").map { translate("documents.figure.origine.$it") }
    return barresEmpilees(
        barres, series, PALETTE.take(3), titre, null,
        translate("documents.figure.origine.axe"), 3.6 + 1.1 * barres.size, "$titre, ${animal.nom}"
    )
}

/** Principaux apports, quand le document n'en choisit pas. */
private const val APPORTS_PRINCIPAUX = "ENERGIE+PROTEINE+LIPIDE+ENA+CELLULOSE+CAL+PHOS+NA+K+ZN+O6+O3"

private suspend fun DossierConsultation.figureContributions(i: Int, choix: List<Nutrient>?): FigureModule? {
    val a = analyses.getOrNull(i) ?: return null
    val nutriments = choix ?: nutrimentsChoisis(APPORTS_PRINCIPAUX)
    val noms =
        rations[i].alimentMutableList.map { it.aliment?.nom?.ifBlank { null } ?: translate("documents.alimentSansNom") }
    // Un aliment présent deux fois dans la ration ne fait qu'une part
    suspend fun parts(n: Nutrient): Map<String, Double> = a.contributions(n)
        .filter { it.part.isFinite() && it.part > 0 }
        .groupBy { noms[it.rang] }.mapValues { (_, l) -> l.sumOf { it.part } }
    val barres = nutriments.distinct().map { it to parts(it) }.filter { it.second.isNotEmpty() }
    if (barres.isEmpty()) return null
    // Couleur d'un aliment : sa place dans la ration. Au-delà de huit, les moins énergétiques sont réunis.
    var aliments = noms.distinct().filter { nom -> barres.any { nom in it.second } }
    val reunis = aliments.size > PALETTE.size
    if (reunis) {
        val energie = parts(NutrientMain.ENERGIE)
        val gardes = aliments.sortedByDescending { energie[it] ?: 0.0 }.take(PALETTE.size - 1).toSet()
        aliments = aliments.filter { it in gardes }
    }
    val series = aliments + listOfNotNull(translate("documents.figure.contributions.autres").takeIf { reunis })
    val titre = translate("documents.figure.contributions.titre")
    return barresEmpilees(
        barres.map { (n, p) ->
            val autres = p.filterKeys { it !in aliments }.values.sum()
            Barre(nomTraduitNutriment(n), aliments.map { p[it] ?: 0.0 } + listOfNotNull(autres.takeIf { reunis }))
        },
        series, PALETTE.take(aliments.size) + listOfNotNull(AUTRES.takeIf { reunis }), titre,
        translate("documents.figure.ration", rations[i].name), translate("documents.figure.contributions.axe"),
        4 + 0.7 * barres.size + 0.5 * ceil(series.size / 2.0), "$titre, ${animal.nom}"
    )
}

/** Barre de 100 % et ses parts, une par série. */
private class Barre(val nom: String, val parts: List<Double>)

/** Nom d'un axe horizontal, sous ses graduations. */
internal fun Toile.nommerAxe(nom: String, gauche: Double, droite: Double, fond: Double) =
    texte((gauche + droite) / 2, fond + 20, nom, 8.5, ENCRE_2, cale = Cale.CENTRE)

/** Barres horizontales de 100 %, une couleur par série, part écrite dans les segments assez larges. */
private fun barresEmpilees(
    barres: List<Barre>, series: List<String>, couleurs: List<Color>, titre: String, sousTitre: String?, axe: String,
    hauteur: Double, description: String
): FigureModule = FigureModule(LARGEUR, hauteur, description) {
    val large = series.maxOf { largeurDe(it) } > 125
    val zone = cadre(
        titre, sousTitre,
        legende = series.mapIndexed { i, nom ->
            Legende(nom) { x, y -> rectangle(x - 4.5, y - 4.5, 9.0, 9.0, couleurs[i]) }
        },
        colonnes = if (large) 2 else minOf(3, series.size)
    )
    val noms = barres.map { Toile.couper(it.nom.ifBlank { "?" }, 150.0) }
    val gauche = zone.gauche + noms.maxOf { largeurDe(it) } + 6
    val fond = zone.bas - 25
    fun x(p: Double) = gauche + p / 100 * (zone.droite - 6 - gauche)
    val graduations = listOf(0.0, 25.0, 50.0, 75.0, 100.0)
    grilleVerticale(graduations, graduations.map { pour100(it) }, zone.haut, fond, ::x)
    nommerAxe(axe, gauche, zone.droite, fond)
    val pas = (fond - zone.haut) / barres.size
    barres.forEachIndexed { i, b ->
        val centre = zone.haut + pas * (i + 0.5)
        val lignes = noms[i].count { it == '\n' }
        texte(gauche - 6, centre - lignes * 8.0 * Toile.INTERLIGNE / 2, noms[i], couleur = ENCRE_2, cale = Cale.DROITE)
        var cumul = 0.0
        b.parts.forEachIndexed { k, part ->
            if (part > 0) {
                rectangle(
                    x(cumul), centre - pas * 0.31, x(cumul + part) - x(cumul), pas * 0.62, couleurs[k], Color.White, 1.2
                )
                if (part >= 7) texte(
                    (x(cumul) + x(cumul + part)) / 2, centre, pour100(part), couleur = couleurs[k].encreDessus(),
                    cale = Cale.CENTRE
                )
                cumul += part
            }
        }
    }
}
