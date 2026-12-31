package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.BilanMatiere
import fr.vetbrain.vetnutri_mp.Data.EtapeFabrication
import fr.vetbrain.vetnutri_mp.Data.ProcedeFabrication
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.effetVise
import fr.vetbrain.vetnutri_mp.Data.temperatureApresFiliere
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.texte
import kotlin.math.abs

private val TeinteFleche = Color(0xFF7A8A8A)

/** En deçà de cette masse (kg), l'eau ajoutée ou retirée n'est que l'arrondi du bilan. */
private const val EAU_NULLE = 1e-6

/** « 102,3 kg · 9,8 % d'eau », ce qui passe d'une étape à la suivante. */
private fun flux(b: BilanMatiere): String =
    translate("fabrication.diagramme.flux", nombreCourt(b.masse, 1), nombreCourt(b.humidite, 1))

/**
 * Diagramme de fabrication : une étape par cadre, de haut en bas ; à gauche ce qui entre, à droite
 * l'eau ajoutée ou évaporée, entre deux cadres la masse et l'humidité. Sans formule calculée
 * ([resultat] null), seules les températures et les durées sont connues.
 */
@Composable
internal fun DiagrammeFabrication(
    procede: ProcedeFabrication,
    profil: ProfilThermique?,
    resultat: ResultatFabrication?
) {
    if (profil == null) {
        ProcedeInvalide()
        return
    }
    Text(
        if (resultat == null) translate("fabrication.diagramme.sansFormule")
        else translate("fabrication.diagramme.aide", nombreCourt(resultat.configuration.tailleLot, 1)),
        fontSize = 12.sp, color = couleurDiscrete()
    )
    if (resultat != null) {
        val fournie = resultat.chaleur.filterNotNull().sumOf { it.total.coerceAtLeast(0.0) }
        if (fournie > 0.0) Text(
            translate("fabrication.diagramme.chaleurTotale", nombreCourt(resultat.parTonne(fournie), 0)),
            fontSize = 12.sp, color = couleurDiscrete()
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val etroit = maxWidth < AppSizes.breakpointCompact
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            procede.etapes.forEachIndexed { i, e ->
                if (i > 0) FlecheVersLeBas(resultat?.bilan?.getOrNull(i - 1)?.let(::flux))
                val cadre: @Composable (Modifier) -> Unit = { CadreEtape(e, i, profil, resultat, it) }
                val bilan = resultat?.bilan?.getOrNull(i)
                if (etroit) EtapeEnColonne(bilan, cadre) else EtapeEnLigne(bilan, cadre)
            }
            FlecheVersLeBas(null)
            ProduitFini(resultat?.bilan?.lastOrNull())
        }
    }
}

/** Petit écran : ce qui entre, le cadre, puis l'eau, l'un sous l'autre. */
@Composable
private fun EtapeEnColonne(bilan: BilanMatiere?, cadre: @Composable (Modifier) -> Unit) {
    if (bilan != null && bilan.entrees.isNotEmpty()) {
        Entrees(bilan, Modifier.fillMaxWidth(), TextAlign.Center)
        FlecheVersLeBas(null)
    }
    cadre(Modifier.fillMaxWidth())
    if (bilan != null) Eau(bilan, Modifier.fillMaxWidth().padding(top = 4.dp), TextAlign.Center)
}

/** Ce qui entre à gauche du cadre, l'eau à sa droite. */
@Composable
private fun EtapeEnLigne(bilan: BilanMatiere?, cadre: @Composable (Modifier) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (bilan != null && bilan.entrees.isNotEmpty()) {
                Entrees(bilan, Modifier.weight(1f), TextAlign.End)
                FlecheHorizontale(versLaGauche = false)
            }
        }
        cadre(Modifier.width(320.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (bilan != null && (bilan.eauAjoutee > EAU_NULLE || bilan.eauRetiree > EAU_NULLE)) {
                FlecheHorizontale(versLaGauche = bilan.eauAjoutee > EAU_NULLE)
                Eau(bilan, Modifier.weight(1f), TextAlign.Start)
            }
        }
    }
}

/** Bas du diagramme : l'aliment, sa masse et son humidité si la formule est calculée. */
@Composable
private fun ProduitFini(bilan: BilanMatiere?) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.background(VetNutriColors.Primary, RoundedCornerShape(22.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            listOfNotNull(translate("fabrication.diagramme.produit"), bilan?.let(::flux)).joinToString(" · "),
            color = VetNutriColors.OnPrimary,
            fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
    }
}

/** Une étape : réglages, températures du produit, chaleur, perte la plus forte et effet sanitaire. */
@Composable
private fun CadreEtape(
    e: EtapeFabrication,
    i: Int,
    profil: ProfilThermique,
    resultat: ResultatFabrication?,
    modifier: Modifier
) {
    val maximum = profil.temperatureMax(i)
    val sortie = profil.temperatureSortie(i)
    val effet = e.type.effetVise
    val forme = RoundedCornerShape(8.dp)
    Row(
        modifier.height(IntrinsicSize.Min).background(MaterialTheme.colors.surface, forme)
            .border(1.dp, if (effet == null) TeinteFleche else VetNutriColors.Avertissement, forme)
    ) {
        Box(
            Modifier.width(8.dp).fillMaxHeight()
                .background(teinteChaleur(maximum), RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
        )
        Column(Modifier.weight(1f).padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumeroEtape(i + 1)
                Spacer(Modifier.width(8.dp))
                Text(nomEtape(e), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Text(
                translate("fabrication.diagramme.milieu", nombreCourt(e.consigne, 1), nombreCourt(e.dureeTotale, 1)),
                fontSize = 12.sp
            )
            Text(
                translate("fabrication.diagramme.produitT", nombreCourt(maximum, 0), nombreCourt(sortie, 0)),
                fontSize = 12.sp
            )
            if (resultat != null) CalculEtape(i, profil, resultat)
            if (effet != null) {
                val minutes = remember(profil) { profil.tempsEquivalents(effet) }
                LigneEtat(
                    Icons.Default.Warning,
                    translate("fabrication.diagramme.critique${effet.name}", nombreCourt(minutes[i], 1)),
                    VetNutriColors.Avertissement
                )
            }
        }
    }
}

/** Ce que la formule ajoute au cadre de l'étape [i] : détente en filière, chaleur, perte la plus forte. */
@Composable
private fun CalculEtape(i: Int, profil: ProfilThermique, resultat: ResultatFabrication) {
    temperatureApresFiliere(profil, resultat.bilan, i)?.takeIf { it < profil.temperatureSortie(i) - 1.0 }?.let {
        Text(translate("fabrication.diagramme.detente", nombreCourt(it, 0)), fontSize = 12.sp)
    }
    resultat.chaleur.getOrNull(i)?.let { c ->
        val parTonne = resultat.parTonne(c.total)
        if (abs(parTonne) >= 0.5) Text(
            translate(
                if (parTonne > 0.0) "fabrication.diagramme.chaleurFournie"
                else "fabrication.diagramme.chaleurRetiree",
                nombreCourt(abs(parTonne), 0)
            ),
            fontSize = 12.sp
        )
    }
    val (nutriment, perte) = resultat.teneurs.map { it.nutriment to it.pertesParEtape.getOrElse(i) { 0.0 } }
        .maxByOrNull { it.second } ?: return
    if (perte >= 1.0) Text(
        translate("fabrication.diagramme.perte", nomNutriment(nutriment.label), nombreCourt(perte, 0)),
        fontSize = 11.sp, color = couleurDiscrete()
    )
}

/** Matières premières qui entrent à cette étape, les plus lourdes d'abord. */
@Composable
private fun Entrees(bilan: BilanMatiere, modifier: Modifier, alignement: TextAlign) {
    Column(modifier) {
        bilan.entrees.sortedByDescending { it.masse }.forEach {
            Text(
                "${it.nom} · ${nombreCourt(it.masse, 2)} kg",
                fontSize = 12.sp, textAlign = alignement, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Eau ajoutée ou évaporée ; rien si l'étape n'y touche pas. */
@Composable
private fun Eau(bilan: BilanMatiere, modifier: Modifier, alignement: TextAlign) {
    val texte = when {
        bilan.eauAjoutee > EAU_NULLE -> translate("fabrication.diagramme.eauAjoutee", nombreCourt(bilan.eauAjoutee, 1))
        bilan.eauRetiree > EAU_NULLE -> translate("fabrication.diagramme.eauEvaporee", nombreCourt(bilan.eauRetiree, 1))
        else -> return
    }
    Text(texte, fontSize = 12.sp, textAlign = alignement, modifier = modifier)
}

/** Trait terminé par une pointe, de [de] vers [vers] (sur un même axe horizontal ou vertical). */
private fun DrawScope.fleche(de: Offset, vers: Offset) {
    val pointe = 6.dp.toPx()
    val direction = (vers - de) / (vers - de).getDistance()
    val base = vers - direction * pointe
    val aile = Offset(-direction.y, direction.x) * (pointe * 0.8f)
    drawLine(TeinteFleche, de, base, 2.dp.toPx())
    drawPath(Path().apply {
        moveTo(vers.x, vers.y)
        lineTo(base.x - aile.x, base.y - aile.y)
        lineTo(base.x + aile.x, base.y + aile.y)
        close()
    }, TeinteFleche)
}

/** D'une étape à la suivante, avec ce qui passe ([texte]). */
@Composable
private fun FlecheVersLeBas(texte: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Texte à droite du trait : un vide de même largeur le garde centré
        Spacer(Modifier.width(if (texte == null) 0.dp else 170.dp))
        Canvas(Modifier.width(16.dp).height(30.dp)) {
            fleche(Offset(size.width / 2, 0f), Offset(size.width / 2, size.height))
        }
        if (texte != null) Text(
            texte, fontSize = 11.sp, color = couleurDiscrete(), modifier = Modifier.width(170.dp).padding(start = 4.dp)
        )
    }
}

@Composable
private fun FlecheHorizontale(versLaGauche: Boolean) {
    Canvas(Modifier.padding(horizontal = 4.dp).width(30.dp).height(16.dp)) {
        val gauche = Offset(0f, size.height / 2)
        val droite = Offset(size.width, size.height / 2)
        if (versLaGauche) fleche(droite, gauche) else fleche(gauche, droite)
    }
}
