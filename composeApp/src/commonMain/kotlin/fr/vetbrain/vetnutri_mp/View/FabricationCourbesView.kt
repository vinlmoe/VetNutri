package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.CinetiqueNutriment
import fr.vetbrain.vetnutri_mp.Data.EffetThermique
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ProcedeFabrication
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Data.avisProcede
import fr.vetbrain.vetnutri_mp.Data.comparerMesures
import fr.vetbrain.vetnutri_mp.Data.effetVise
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.texte

/** Nutriments dont la courbe est montrée d'emblée, dans l'ordre des teintes. */
private val nutrimentsMontres = listOf(NutrientVitam.VITB1, NutrientVitam.VITA, NutrientVitam.VITB9, NutrientVitam.VITE)

/** Courbes du procédé : température, vitamines qui restent, stérilisation ou pasteurisation acquise. */
@Composable
internal fun CourbesFabrication(p: ParametresFabrication, profil: ProfilThermique?) {
    if (profil == null) {
        ProcedeInvalide()
        return
    }
    val vises = profil.etapes.mapNotNull { it.type.effetVise }.toSet()
    // Une extrusion dure une minute sur une heure de procédé : à l'échelle du temps elle ne se verrait pas
    var tempsReel by remember(profil.etapes.size) {
        mutableStateOf(profil.etapes.none { it.dureeTotale < 0.03 * profil.dureeTotale })
    }
    // Instant montré, commun aux trois graphiques
    val curseur = remember(profil) { mutableStateOf<Int?>(null) }
    val axe = remember(profil, tempsReel) { AxeTemps(profil, tempsReel) }

    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        EffetThermique.entries.filter { it in vises }.forEach { IndicateurSanitaire(it, profil) }
        Indicateur(translate("fabrication.kpi.tMax"), nombreCourt(profil.points.maxOf { it.produit }, 0) + " °C", null)
        Indicateur(translate("fabrication.kpi.duree"), dureeLisible(profil.dureeTotale), null)
    }
    remember(p.procede, profil) { avisProcede(p.procede, profil) }.forEach { Bandeau(it.texte, it.couleur, it.icone) }
    if (vises.isNotEmpty()) Aide(translate("fabrication.validationSanitaire"))
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        PuceFiltre(translate("fabrication.courbes.etapesEgales"), !tempsReel, { tempsReel = false })
        PuceFiltre(translate("fabrication.courbes.tempsReel"), tempsReel, { tempsReel = true })
    }
    CourbeTemperature(p.procede, profil, axe, curseur)
    CourbesRetention(p.cinetiques.filter { it.agit }, profil, axe, curseur)
    // Un procédé qui stérilise et pasteurise se juge sur la stérilisation
    val effet = vises.minOrNull()
    if (effet != null) CourbeCumul(effet, profil, axe, curseur)
    TableauEtapes(profil, effet)
}

/** Minutes équivalentes acquises face au minimum à atteindre. */
@Composable
private fun IndicateurSanitaire(effet: EffetThermique, profil: ProfilThermique) {
    val (minutes, decimales) = when (effet) {
        EffetThermique.F0 -> profil.f0 to 1
        EffetThermique.P70 -> profil.p70 to 0
    }
    Indicateur(
        translate("fabrication.kpi.${effet.name.lowercase()}"),
        nombreCourt(minutes, decimales) + " min",
        translate("fabrication.kpi.minimum", nombreCourt(effet.repere, 0)),
        couleur = couleurConformite(minutes >= effet.repere)
    )
}

/** Températures du produit et du milieu, et relevés de l'atelier s'il y en a. */
@Composable
private fun CourbeTemperature(
    procede: ProcedeFabrication,
    profil: ProfilThermique,
    axe: AxeTemps,
    curseur: MutableState<Int?>
) {
    val comparaison = remember(procede, profil) { comparerMesures(procede, profil) }
    val produit = translate("fabrication.courbes.produit")
    val milieu = translate("fabrication.courbes.milieu")
    val courbes = remember(profil, produit, milieu) {
        val points = profil.points
        listOf(
            CourbeTemps(produit, DoubleArray(points.size) { points[it].produit }, teintesCourbes[0]),
            CourbeTemps(milieu, DoubleArray(points.size) { points[it].milieu }, teintesCourbes[1], pointilles = true)
        )
    }
    CarteResultat(translate("fabrication.courbes.temperature"), translate("fabrication.courbes.temperatureAide")) {
        GrapheTemps(
            axe, courbes, "°C", curseur,
            mesures = comparaison?.let { PointsMesures(translate("fabrication.courbes.mesures"), it.mesures) }
        )
        comparaison?.let { Text(resumeComparaison(it), fontSize = 12.sp) }
    }
}

/** Part de chaque nutriment qui reste au fil du procédé, parmi les [actives] ; une puce par nutriment. */
@Composable
private fun CourbesRetention(
    actives: List<CinetiqueNutriment>,
    profil: ProfilThermique,
    axe: AxeTemps,
    curseur: MutableState<Int?>
) {
    // Une teinte par nutriment, gardée tant qu'il est affiché
    val teintes = remember {
        mutableStateMapOf<String, Int>().apply { nutrimentsMontres.forEachIndexed { i, n -> put(n.label, i) } }
    }
    CarteResultat(translate("fabrication.courbes.retention"), translate("fabrication.courbes.retentionAide")) {
        FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
            actives.forEach { c ->
                val affichee = c.nutriment in teintes
                PuceFiltre(nomNutriment(c.nutriment), affichee, {
                    if (affichee) teintes.remove(c.nutriment)
                    else teintesCourbes.indices.firstOrNull { it !in teintes.values }
                        ?.let { teintes[c.nutriment] = it }
                })
            }
        }
        val courbes = remember(profil, actives, teintes.toMap()) {
            actives.filter { it.nutriment in teintes }.map { c ->
                val valeurs = c.courbeRetention(profil)
                val teinte = teintesCourbes[teintes.getValue(c.nutriment)]
                CourbeTemps(nomNutriment(c.nutriment), DoubleArray(valeurs.size) { valeurs[it] * 100.0 }, teinte)
            }
        }
        if (courbes.isEmpty())
            Text(translate("fabrication.courbes.aucuneRetention"), fontSize = 12.sp, color = couleurDiscrete())
        else GrapheTemps(axe, courbes, "%", curseur, minimum = 0.0, maximum = 100.0)
    }
}

/** Minutes équivalentes qui s'accumulent, face au repère à atteindre. */
@Composable
private fun CourbeCumul(
    effet: EffetThermique,
    profil: ProfilThermique,
    axe: AxeTemps,
    curseur: MutableState<Int?>
) {
    val cle = effet.name.lowercase()
    val nom = translate("fabrication.kpi.$cle")
    val courbes = remember(profil, effet, nom) {
        listOf(CourbeTemps(nom, profil.cumulEquivalent(effet), teintesCourbes[0]))
    }
    CarteResultat(translate("fabrication.courbes.cumul", nom), translate("fabrication.courbes.${cle}Aide")) {
        GrapheTemps(
            axe, courbes, "min", curseur, minimum = 0.0,
            repere = RepereHorizontal(
                effet.repere, translate("fabrication.courbes.repere", nombreCourt(effet.repere, 0))
            )
        )
    }
}

/**
 * Les chiffres des courbes, étape par étape. Une extrusion ou un séchage n'a pas de valeur
 * pasteurisatrice utile : sans étape faite pour assainir ([effet] null), pas de colonne.
 */
@Composable
private fun TableauEtapes(profil: ProfilThermique, effet: EffetThermique?) {
    val minutes = remember(profil, effet) { effet?.let { profil.tempsEquivalents(it) } }
    CarteResultat(translate("fabrication.tableau.titre")) {
        LigneTableau(
            listOf("etape", "duree", "tMax", "tSortie").map { translate("fabrication.tableau.$it") } +
                listOfNotNull(effet?.let { "${it.name} (min)" }),
            entete = true
        )
        Divider()
        profil.etapes.forEachIndexed { i, e ->
            LigneTableau(
                listOfNotNull(
                    "${i + 1}. ${nomEtape(e)}",
                    dureeLisible(e.dureeTotale),
                    nombreCourt(profil.temperatureMax(i), 0) + " °C",
                    nombreCourt(profil.temperatureSortie(i), 0) + " °C",
                    minutes?.get(i)?.let { if (it < 0.005) "0" else nombreCourt(it, if (it < 100.0) 2 else 0) }
                ),
                entete = false
            )
        }
    }
}

/** Une ligne du tableau : la première colonne à gauche et deux fois plus large. */
@Composable
private fun LigneTableau(cellules: List<String>, entete: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        cellules.forEachIndexed { i, texte ->
            Text(
                texte,
                fontSize = if (entete) 11.sp else 12.sp,
                color = if (entete) couleurDiscrete() else Color.Unspecified,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                modifier = Modifier.weight(if (i == 0) 2f else 1f)
            )
        }
    }
}
