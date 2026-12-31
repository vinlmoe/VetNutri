package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ConstantesChienV2
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.Intervalle
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ModelePoidsChienV2
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ResultatPrevision
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Ce que le graphique montre d'un résultat : durée, bande, échelle des poids et sort de chaque pesée. */
private class DonneesGraphique(r: ResultatPrevision) {
    private val e = r.entrees

    /** Dernier jour montré : deux semaines après le dernier repère, dans l'horizon du modèle. */
    val jourMax = (listOfNotNull(
        e.jourConsultation + ConstantesChienV2.DELAI_ENTRETIEN_JOURS,
        r.proposition?.jourCible,
        e.pesees.maxOfOrNull { it.jour },
        r.atteinte?.auPlusTard?.let { e.jourConsultation + 7 * it }
    ).max() + 14).coerceAtMost(ConstantesChienV2.HORIZON_MAX_JOURS)

    val bande = r.bande.filter { it.first <= jourMax }

    /** Graduations des poids : la première et la dernière bornent l'échelle. */
    val echelle: List<Double> =
        (bande.flatMap { listOf(it.second.bas, it.second.haut) } + e.pesees.map { it.poids } + e.poidsVise)
            .let { graduations(it.min(), it.max()) }

    val utilisees = r.peseesUtilisees.map { it.jour }.toSet()
    val horsIntervalle = r.peseesHorsIntervalle.map { it.jour }.toSet()
}

/**
 * Pesées (pleines si utilisées, creuses sinon, rouges hors intervalle), périodes de ration, bande de
 * prévision à 95 % avec la ration en cours, poids visé et date de la consultation.
 */
@Composable
internal fun GraphiquePrevision(r: ResultatPrevision, montrerProposition: Boolean) {
    val e = r.entrees
    val donnees = remember(r) { DonneesGraphique(r) }
    val mesureur = rememberTextMeasurer()
    val encre = MaterialTheme.colors.onSurface
    val style = MaterialTheme.typography.caption.copy(fontSize = 10.sp, color = encre.copy(alpha = 0.75f))
    val grille = encre.copy(alpha = 0.12f)
    val kcalParJour = translate("unite.kcalParJour")

    Canvas(Modifier.fillMaxWidth().height(260.dp)) {
        val gauche = 40.dp.toPx()
        val droite = size.width - 8.dp.toPx()
        val haut = 16.dp.toPx()
        val bas = size.height - 22.dp.toPx()
        val poidsMin = donnees.echelle.first()
        val poidsMax = donnees.echelle.last()
        fun x(jour: Int) = gauche + jour.toFloat() / donnees.jourMax * (droite - gauche)
        fun y(poids: Double) = bas - ((poids - poidsMin) / (poidsMax - poidsMin)).toFloat() * (bas - haut)

        // Poids en ordonnée, semaines en abscisse (une étiquette toutes les quatre)
        donnees.echelle.forEach { poids ->
            drawLine(grille, Offset(gauche, y(poids)), Offset(droite, y(poids)))
            val texte = mesureur.measure(poidsPrevu(poids), style)
            drawText(texte, topLeft = Offset(gauche - texte.size.width - 4f, y(poids) - texte.size.height / 2f))
        }
        (0..donnees.jourMax step 28).forEach { jour ->
            val texte = mesureur.measure("S${jour / 7}", style)
            drawText(texte, topLeft = Offset(x(jour) - texte.size.width / 2f, bas + 4f))
        }

        // Périodes de ration : fond alterné et énergie
        e.rations.forEachIndexed { i, ration ->
            if (ration.debutJour >= donnees.jourMax) return@forEachIndexed
            val debut = x(ration.debutJour)
            val fin = x(e.rations.getOrNull(i + 1)?.debutJour ?: donnees.jourMax)
            if (i % 2 == 1) drawRect(grille, Offset(debut, haut), Size(fin - debut, bas - haut))
            val texte = mesureur.measure("${energiePrevue(ration.kcalParJour)} $kcalParJour", style)
            drawText(texte, topLeft = Offset(debut + 3f, 0f))
        }

        // Bande à 95 % et moyenne
        fun courbe(poids: (Intervalle) -> Double) = Path().apply {
            donnees.bande.forEachIndexed { i, (jour, iv) ->
                if (i == 0) moveTo(x(jour), y(poids(iv))) else lineTo(x(jour), y(poids(iv)))
            }
        }
        val contour = courbe { it.haut }.apply {
            donnees.bande.asReversed().forEach { (jour, iv) -> lineTo(x(jour), y(iv.bas)) }
            close()
        }
        drawPath(contour, VetNutriColors.Primary.copy(alpha = 0.18f))
        drawPath(courbe { it.moyenne }, VetNutriColors.Primary, style = Stroke(2.dp.toPx()))

        // Poids visé et date de la consultation
        drawLine(
            color = VetNutriColors.Conforme,
            start = Offset(gauche, y(e.poidsVise)),
            end = Offset(droite, y(e.poidsVise)),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )
        val consultation = x(e.jourConsultation)
        drawLine(encre.copy(alpha = 0.4f), Offset(consultation, haut), Offset(consultation, bas))

        // Pesées, poids initial compris ; le modèle les range au jour pair
        drawCircle(encre, 4.dp.toPx(), Offset(x(0), y(e.chien.poidsInitial)))
        e.pesees.forEach { pesee ->
            val jour = ModelePoidsChienV2.jourPair(pesee.jour)
            drawCircle(
                color = if (jour in donnees.horsIntervalle) VetNutriColors.HorsLimites else encre,
                radius = 4.dp.toPx(),
                center = Offset(x(pesee.jour), y(pesee.poids)),
                style = if (jour in donnees.utilisees) Fill else Stroke(1.5.dp.toPx())
            )
        }
        val proposition = r.proposition
        if (montrerProposition && proposition != null && !proposition.bloquee) drawCircle(
            color = VetNutriColors.Conforme,
            radius = 5.dp.toPx(),
            center = Offset(x(proposition.jourCible), y(proposition.poidsCible)),
            style = Stroke(2.dp.toPx())
        )
    }
    NotePrevision(translate("prevision.chart.legend"))
}
