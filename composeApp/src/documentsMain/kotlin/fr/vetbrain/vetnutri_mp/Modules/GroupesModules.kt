package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** Rations d'un groupe : des identifiants seulement, les valeurs se relisent dans la base. */
@Serializable
internal data class GroupeRations(val nom: String, val rations: List<String>)

/** Comparaison enregistrée. [cle] : son nom dans un document, donné une fois pour toutes. */
@Serializable
internal data class Comparaison(
    override val cle: String, override val nom: String, val groupes: List<GroupeRations>
) : Enregistre

/** Une couleur par groupe. */
internal val GROUPES_MAX = PALETTE.size

/** Au-delà, les cadres d'une figure ne se lisent plus. */
internal const val VALEURS_MAX = 12

/** En dessous, les quartiles n'ont pas de sens : les points seuls. */
internal const val BOITE_MIN = 3

/** Valeurs d'une ration qui ne sont pas des nutriments. */
internal enum class ValeurBilan(val cle: String, private val symbole: String, val lire: (BilanRation) -> Double?) {
    ENERGIE("energie", "unite.kcalParJour", { it.apport }),
    COUVERTURE("couverture", "%", { it.couverture }),
    DENSITE("densite", "kcal/kg", { it.densite }),
    QUANTITE("quantite", "unite.grammesParJour", { it.quantite }),
    BESOIN("besoin", "unite.kcalParJour", { it.besoin }),
    COEFFICIENT("coefficient", "", { it.coefficient });

    val libelle: String get() = translate("documents.groupes.valeur.$cle")

    /** Une unité par jour se traduit ; les autres s'écrivent partout de même. */
    val unite: String get() = if (symbole.startsWith("unite.")) translate(symbole) else symbole
}

/** Valeur comparée d'une ration à l'autre ; [cle] : son nom dans un document. */
internal sealed interface ValeurComparee {
    val cle: String

    class Bilan(val valeur: ValeurBilan) : ValeurComparee {
        override val cle: String get() = valeur.cle
    }

    /** Apport d'un nutriment, et à quoi le rapporter. */
    class Apport(val nutriment: Nutrient, val expression: Expression) : ValeurComparee {
        override val cle: String
            get() = nutriment.label + if (expression == Expression.JOUR) "" else ".${expression.cle}"
    }

    companion object {
        /** « energie+PROTEINE.densite » */
        fun lire(texte: String): List<ValeurComparee> {
            val nutriments = tousLesNutriments()
            val valeurs = texte.split('+').map { it.trim() }.filter { it.isNotEmpty() }.map { v ->
                ValeurBilan.entries.firstOrNull { it.cle.equals(v, ignoreCase = true) }?.let { return@map Bilan(it) }
                val nom = v.substringBefore('.')
                val nutriment = nutriments.firstOrNull { it.label.equals(nom, ignoreCase = true) }
                val expression = if ('.' in v) Expression.de(v.substringAfter('.')) else Expression.JOUR
                if (nutriment == null || expression == null) {
                    val connues = ValeurBilan.entries.map { it.cle } + nutriments.map { it.label }
                    throw ErreurModule(translate("documents.erreur.valeurInconnue", v) + suggestion(nom, connues))
                }
                // Un rapport (Ca/P) ne s'exprime que d'une façon
                Apport(nutriment, if (estNutrimentAnalysisRatio(nutriment)) Expression.JOUR else expression)
            }.distinctBy { it.cle }
            if (valeurs.isEmpty()) throw ErreurModule(translate("documents.erreur.aucuneValeur"))
            if (valeurs.size > VALEURS_MAX) {
                throw ErreurModule(translate("documents.erreur.tropDeValeurs", VALEURS_MAX.toString()))
            }
            return valeurs
        }
    }
}

/** Ce que l'on compare ; [colonnes] : ce qui désigne chaque valeur dans un tableau de données. */
internal enum class Compares(val cle: String, val colonnes: List<String>) {
    RATIONS("rations", listOf("animal", "date", "ration")), ALIMENTS("aliments", listOf("aliment", "marque"))
}

/** Valeur d'une ration ou d'un aliment dans son groupe ([groupe] : rang). [complet] faux : c'est un minimum. */
internal class DonneeGroupe(val groupe: Int, val valeur: Double, val complet: Boolean, val origine: List<String>)

/** Une valeur comparée, avec ses rations. */
internal class PanneauGroupes(val description: String, val unite: String, val donnees: List<DonneeGroupe>) {
    val intitule: String get() = if (unite.isBlank()) description else "$description ($unite)"
}

/** Groupes comparés, avec les valeurs montrées ; [notes] : ce qui manque. */
internal class DonneesGroupes(
    val nom: String, val groupes: List<String>, val panneaux: List<PanneauGroupes>, val notes: List<String>,
    val compares: Compares = Compares.RATIONS
) {
    val titre: String get() = nom.ifBlank { translate("documents.groupes.titre") }
}

/** Valeurs de chaque ration de la comparaison, relues dans la base. */
internal suspend fun SourceModules.donneesGroupes(
    comparaison: Comparaison, valeurs: List<ValeurComparee>
): DonneesGroupes {
    if (comparaison.groupes.size > GROUPES_MAX) {
        throw ErreurModule(translate("documents.erreur.tropDeGroupes", GROUPES_MAX.toString()))
    }
    val demandees = comparaison.groupes.flatMap { it.rations }.distinct()
    val analyses = analyses(demandees)
    if (analyses.isEmpty()) throw ErreurModule(translate("documents.erreur.comparaisonSansRation"))
    val expressions = valeurs.filterIsInstance<ValeurComparee.Apport>().map { it.expression }.distinct()
    val lignes = expressions.associateWith { e ->
        analyses.mapValues { (_, a) -> a.second.exprimer(e).associateBy { it.etiquette } }
    }

    /** Donnée de chaque ration de la base ; [lire] rend la valeur, et faux si elle n'est qu'un minimum. */
    fun donnees(lire: (String, AnalyseRation) -> Pair<Double, Boolean>?): List<DonneeGroupe> =
        comparaison.groupes.flatMapIndexed { g, groupe ->
            groupe.rations.mapNotNull { id ->
                val (ration, analyse) = analyses[id] ?: return@mapNotNull null
                lire(id, analyse)?.let { (valeur, complet) ->
                    val origine = listOf(ration.animal, ration.date?.toString() ?: ABSENT, ration.nom)
                    DonneeGroupe(g, valeur, complet, origine)
                }
            }
        }
    val panneaux = valeurs.map { v ->
        when (v) {
            is ValeurComparee.Bilan -> PanneauGroupes(
                v.valeur.libelle, v.valeur.unite, donnees { _, a -> v.valeur.lire(a.bilan)?.let { it to true } }
            )
            is ValeurComparee.Apport -> {
                var unite = ""
                val lues = donnees { id, _ ->
                    lignes.getValue(v.expression).getValue(id)[v.nutriment.label]
                        ?.takeUnless { it.sansDonnee || !it.valeur.isFinite() }
                        ?.also { unite = it.unite }?.let { it.valeur to (it.complet || it.rapport) }
                }
                PanneauGroupes(nomTraduitNutriment(v.nutriment), unite, lues)
            }
        }
    }
    val absentes = demandees.size - analyses.size
    return DonneesGroupes(
        comparaison.nom,
        comparaison.groupes.mapIndexed { i, g ->
            g.nom.ifBlank { translate("documents.fenetre.groupes.nom", (i + 1).toString()) }
        },
        panneaux.filter { it.donnees.isNotEmpty() },
        listOfNotNull(
            translate("documents.groupes.noteAbsentes", absentes.toString()).takeIf { absentes > 0 },
            noteSansDonnee(panneaux.filter { it.donnees.isEmpty() }.map { it.description })
        )
    )
}

/** « groupes.croquettes-menagere.PROTEINE.densite+CAL.densite » : comparaison et valeurs ; null pour un autre nom. */
internal fun lireNomGroupes(nom: String): Pair<String, String>? {
    if (!nom.startsWith("groupes.", ignoreCase = true)) return null
    val reste = nom.substring("groupes.".length)
    val valeurs = reste.substringAfter('.', "")
    if (valeurs.isBlank()) throw ErreurModule(translate("documents.erreur.groupesSansValeur", nom.trimEnd('.')))
    return reste.substringBefore('.') to valeurs
}

/** Comparaison et valeurs que désigne un [nom] lu par [lireNomGroupes]. */
internal suspend fun SourceModules.donneesGroupes(
    nom: Pair<String, String>, comparaisons: Comparaisons
): DonneesGroupes = donneesGroupes(comparaisons.trouver(nom.first), ValeurComparee.lire(nom.second))

/**
 * Ce que désigne un nom de document qui ne parle d'aucun animal : une comparaison de rations ou une analyse d'aliments.
 */
internal class ContenuLibre(
    val code: String, val titre: String, val figure: suspend () -> FigureModule?,
    val tableau: suspend () -> TableauModule?
) {
    companion object {
        const val GROUPES = "groupes"

        /** Codes qui, dans un document, tiennent lieu d'animal. */
        val CODES = setOf(GROUPES, NomAliments.ANALYSE)

        fun est(nom: String): Boolean = CODES.any { nom.startsWith("$it.", ignoreCase = true) }
    }
}

/** Null pour un nom qui désigne un élément de la consultation en cours. */
internal suspend fun SourceModules.contenuLibre(nom: String, genre: Genre, enregistres: Enregistres): ContenuLibre? {
    lireNomGroupes(nom)?.let { groupes ->
        val d = donneesGroupes(groupes, enregistres.comparaisons)
        return ContenuLibre(ContenuLibre.GROUPES, d.nom, { d.figure() }, { d.tableau() })
    }
    return NomAliments.lire(nom, genre)?.let { n ->
        val d = donneesAliments(enregistres.analyses.trouver(n.cle), n.matiereSeche)
        ContenuLibre(NomAliments.ANALYSE, d.analyse.nom, { d.figure(n) }, { d.tableau(n) })
    }
}

/** Boîte à moustaches par groupe et par valeur, chaque ration étant aussi montrée par un point. */
internal fun DonneesGroupes.figure(): FigureModule? {
    if (panneaux.isEmpty()) return null
    val colonnes = floor(16 / (1.2 + 1.7 * groupes.size)).toInt().coerceIn(1, panneaux.size)
    val rangees = (panneaux.size + colonnes - 1) / colonnes
    val statistiques = panneaux.map { p ->
        groupes.indices.map { g ->
            val siennes = p.donnees.filter { it.groupe == g }
            siennes to if (siennes.size >= BOITE_MIN) StatistiquesBoite.de(siennes.map { it.valeur }) else null
        }
    }
    val boites = statistiques.any { p -> p.any { it.second != null } }
    val toutesNotes = listOfNotNull(
        translate("documents.groupes.${if (boites) "noteBoite" else "notePoints"}.${compares.cle}"),
        translate("documents.figure.cercleVide").takeIf { panneaux.any { p -> p.donnees.any { !it.complet } } }
    ) + notes
    val hauteur = 2.6 + rangees * minOf(5.6, maxOf(3.6, 21.5 / rangees))
    val description = "$titre${deuxPoints()} ${panneaux.joinToString(", ") { it.intitule }}"
    return FigureModule(16.0, hauteur, description) {
        val zone = cadre(titre, notes = toutesNotes)
        val l = (zone.droite + 6 - zone.gauche - 12.0 * (colonnes - 1)) / colonnes
        val h = (zone.hauteur - 10.0 * (rangees - 1)) / rangees
        panneaux.forEachIndexed { i, p ->
            val (x, y) = zone.gauche + (i % colonnes) * (l + 12) to zone.haut + (i / colonnes) * (h + 10)
            panneau(p, statistiques[i], groupes, x, y, l, h)
        }
    }
}

/** Une valeur comparée, dans un cadre de [l] sur [h] posé en [x0], [y0]. */
private fun Toile.panneau(
    p: PanneauGroupes, statistiques: List<Pair<List<DonneeGroupe>, StatistiquesBoite?>>, groupes: List<String>,
    x0: Double, y0: Double, l: Double, h: Double
) {
    val intitule = Toile.couper(p.intitule, l, 8.5, true)
    texte(x0, y0 + 5, intitule, 8.5, gras = true)
    val haut = y0 + Toile.hauteurDe(intitule, 8.5) + 5
    var bas = p.donnees.minOf { it.valeur }
    var sommet = p.donnees.maxOf { it.valeur }
    if (sommet - bas < 1e-9 * maxOf(1.0, abs(sommet))) {
        val marge = maxOf(abs(sommet) * 0.05, 1e-6)
        bas -= marge
        sommet += marge
    }
    val etendue = sommet - bas
    // Place de l'effectif sous les points
    val plancher = bas - etendue * 0.17
    val plafond = sommet + etendue * 0.06
    val graduations = graduer(plancher, plafond, 4)
    val textes = nommerGraduations(graduations)
    val gauche = x0 + textes.maxOf { largeurDe(it) } + 5
    val pas = (x0 + l - gauche) / groupes.size
    val noms = groupes.map { Toile.resumer(it, pas - 4, 3) }
    val fond = y0 + h - noms.maxOf { Toile.hauteurDe(it, 8.0) } - 5
    fun y(v: Double) = fond - (v - plancher) / (plafond - plancher) * (fond - haut)
    grilleHorizontale(graduations, textes, gauche, x0 + l, ecart = 4.0, y = ::y)
    statistiques.forEachIndexed { g, (donnees, boite) ->
        val centre = gauche + pas * (g + 0.5)
        val couleur = PALETTE[g]
        val demi = minOf(pas * 0.31, 30.0)
        texte(centre, fond + 9, noms[g], cale = Cale.CENTRE)
        val effectif = "n${INSECABLE}=$INSECABLE${donnees.size}"
        // Fond blanc : une ligne de la grille ne barre pas l'effectif
        rectangle(centre - largeurDe(effectif, 7.5) / 2 - 2, fond - 11, largeurDe(effectif, 7.5) + 4, 9.5, Color.White)
        texte(centre, fond - 6, effectif, 7.5, ENCRE_2, cale = Cale.CENTRE)
        if (boite != null) {
            ligne(centre, y(boite.moustacheHaute), centre, y(boite.q3), couleur, 1.0)
            ligne(centre, y(boite.q1), centre, y(boite.moustacheBasse), couleur, 1.0)
            rectangle(
                centre - demi, y(boite.q3), demi * 2, y(boite.q1) - y(boite.q3), couleur.eclaircie(0.18), couleur, 1.0
            )
            ligne(centre - demi, y(boite.mediane), centre + demi, y(boite.mediane), couleur, 2.0)
        }
        val places = decalages(donnees, etendue).map { (d, decalage) -> d to centre + decalage * minOf(pas, 100.0) }
        // Points très serrés : leur contour blanc effacerait les voisins
        val serres = places.zipWithNext().any { (a, b) -> b.second > a.second && b.second - a.second < 1.6 }
        places.forEach { (d, x) ->
            if (d.complet) rond(x, y(d.valeur), 3.0, couleur, if (serres) couleur else Color.White, 0.7)
            else rond(x, y(d.valeur), 2.6, Color.White, couleur, 1.2)
        }
    }
}

/**
 * Points de même hauteur écartés côte à côte ; toujours pareil, pour qu'une figure relue ne change que si les valeurs
 * changent.
 */
private fun decalages(donnees: List<DonneeGroupe>, etendue: Double): List<Pair<DonneeGroupe, Double>> =
    donnees.groupBy { if (etendue > 0) floor(it.valeur / (etendue / 22)) else 0.0 }.values.flatMap { voisins ->
        val ecart = minOf(0.11, 0.56 / maxOf(1, voisins.size - 1))
        voisins.mapIndexed { i, d -> d to (i - (voisins.size - 1) / 2.0) * ecart }
    }

/** Une ligne par ration ou aliment, et par valeur : ce qu'un logiciel de statistiques attend. */
internal fun DonneesGroupes.brutes(): TableauModule = TableauModule(
    titre,
    (listOf("groupe") + compares.colonnes + listOf("mesure", "unite", "valeur"))
        .map { Colonne(translate("documents.copie.colonne.$it"), it == "valeur") },
    panneaux.flatMap { p ->
        p.donnees.map { d ->
            val valeur = (if (d.complet) "" else "≥") + d.valeur
            LigneTableau(listOf(groupes[d.groupe]) + d.origine + listOf(p.description, p.unite, valeur))
        }
    },
    notes
)

/** Effectif, médiane, quartiles et étendue de chaque groupe. */
internal fun DonneesGroupes.tableau(): TableauModule? {
    if (panneaux.isEmpty()) return null
    fun entre(a: Double, b: Double) = translate("documents.groupes.entre", nombre(a), nombre(b))
    return TableauModule(
        titre,
        listOf("groupe", compares.cle, "mediane", "quartiles", "etendue")
            .map { Colonne(translate("documents.groupes.colonne.$it"), aDroite = it != "groupe") },
        panneaux.flatMap { p ->
            groupes.mapIndexedNotNull { g, nom ->
                val d = p.donnees.filter { it.groupe == g }
                val s = StatistiquesBoite.de(d.map { it.valeur }) ?: return@mapIndexedNotNull null
                LigneTableau(
                    listOf(
                        nom, d.size.toString(), nombre(s.mediane) + if (d.any { !it.complet }) "$INSECABLE*" else "",
                        if (d.size >= BOITE_MIN) entre(s.q1, s.q3) else ABSENT,
                        if (d.size > 1) entre(d.minOf { it.valeur }, d.maxOf { it.valeur }) else ABSENT
                    ),
                    groupe = p.intitule
                )
            }
        },
        listOfNotNull(
            translate("documents.groupes.noteMinimum").takeIf { panneaux.any { p -> p.donnees.any { !it.complet } } }
        ) + notes
    )
}
