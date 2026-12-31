package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.CinetiqueNutriment
import fr.vetbrain.vetnutri_mp.Data.ModePerte
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.TeneurProduit
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.nombreSignificatif

/** Un nutriment est dit perdu au-delà de cet écart : en deçà, ce n'est que l'arrondi du calcul. */
private const val ECART_NUL = 1e-6

private val TeneurProduit.detruit: Boolean
    get() = retention < 1.0 - ECART_NUL

/** Ce que la fabrication laisse de chaque nutriment, les plus détruits d'abord. */
@Composable
internal fun OngletPertes(viewModel: FabricationAlimentViewModel, r: ResultatFabrication) {
    var toutes by remember { mutableStateOf(false) }
    var ouvert by remember { mutableStateOf<String?>(null) }
    var modifie by remember { mutableStateOf<String?>(null) }
    val (tousDetruits, conserves) = r.teneurs.partition { it.detruit }
    val detruits = tousDetruits.sortedBy { it.retention }
    val saisies = remember(r) {
        r.configuration.cinetiques.filter { it.agit && it.perteSaisie }.map { it.nutriment }.toSet()
    }

    CarteResultat(translate("fabrication.pertesResultat.titre"), translate("fabrication.pertesResultat.aide")) {
        FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
            PuceFiltre(
                translate("fabrication.pertesResultat.detruits", detruits.size.toString()), !toutes, { toutes = false }
            )
            PuceFiltre(
                translate("fabrication.pertesResultat.tous", r.teneurs.size.toString()), toutes, { toutes = true }
            )
        }
        if (detruits.isEmpty() && !toutes)
            Text(translate("fabrication.pertesResultat.aucune"), fontSize = 12.sp, color = couleurDiscrete())
        val montres =
            if (toutes) detruits + conserves.sortedBy { nomNutriment(it.nutriment.label) } else detruits
        montres.forEach { t ->
            val label = t.nutriment.label
            LigneTeneur(
                r, t, label in saisies, ouvert == label,
                onModifier = if (CinetiqueNutriment.perteModifiable(t.nutriment)) ({ modifie = label }) else null
            ) { ouvert = if (ouvert == label) null else label }
        }
    }
    modifie?.let { DialogueModifierPerte(viewModel, it) { modifie = null } }
}

/** Teneur d'un nutriment et part conservée ; [ouverte], elle montre la perte de chaque étape. */
@Composable
private fun LigneTeneur(
    r: ResultatFabrication,
    t: TeneurProduit,
    perteSaisie: Boolean,
    ouverte: Boolean,
    onModifier: (() -> Unit)?,
    onBasculer: () -> Unit
) {
    val nom = nomNutriment(t.nutriment.label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(4.dp))
                .clickable(enabled = t.detruit, onClick = onBasculer).padding(vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(nom, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (t.detruit) {
                    val conserve = nombreCourt(t.retention * 100.0, if (t.retention > 0.99) 1 else 0)
                    Text(
                        translate("fabrication.conserve", conserve), fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                    IconeDepli(ouverte, Modifier.size(18.dp))
                }
            }
            if (t.detruit) BarreGrandeur(t.retention.toFloat())
            Text(texteTeneur(r, t, perteSaisie), fontSize = 11.sp, color = couleurDiscrete())
            if (t.partielle) Text(
                translate("fabrication.partInconnue", nombreSignificatif(t.partInconnue)),
                fontSize = 11.sp, color = VetNutriColors.Avertissement
            )
            if (ouverte) PertesDesEtapes(r, t)
        }
        if (onModifier != null) IconButton(onClick = onModifier) {
            Icon(
                Icons.Default.Edit,
                contentDescription = translate("fabrication.modifierPerteTitre", nom),
                tint = VetNutriColors.Primary,
                modifier = Modifier.size(18.dp)
            )
        } else Spacer(Modifier.width(48.dp))
    }
}

/** Teneurs pour 100 g et pour 1000 kcal ; avant et après fabrication si le nutriment est en partie détruit. */
private fun texteTeneur(r: ResultatFabrication, t: TeneurProduit, perteSaisie: Boolean): String {
    val unite = t.nutriment.ue.symbole
    val valeur = nombreSignificatif(t.valeur)
    return listOfNotNull(
        if (t.detruit) translate("fabrication.avantApres", nombreSignificatif(t.sansPerte), valeur, unite)
        else translate("fabrication.pour100g", valeur, unite),
        if (r.energie > 0.0)
            translate("fabrication.pour1000kcal", nombreSignificatif(t.valeur / r.energie * 1000.0), unite)
        else null,
        if (perteSaisie) translate("fabrication.parametre.PERTE").lowercase() else null
    ).joinToString(" · ")
}

/** Perte de chaque étape où elle se voit (0,05 % et plus). */
@Composable
private fun PertesDesEtapes(r: ResultatFabrication, t: TeneurProduit) {
    Column(Modifier.padding(start = 12.dp, top = 4.dp)) {
        t.pertesParEtape.forEachIndexed { i, perte ->
            if (perte >= 0.05) Row {
                Text(
                    "${i + 1}. ${nomEtape(r.configuration.procede.etapes[i])}",
                    fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                Text("−" + pourcent(nombreCourt(perte, 1)), fontSize = 12.sp)
            }
        }
    }
}

/** Réglage de la perte d'un nutriment depuis les résultats ; rien ne change avant « Appliquer ». */
@Composable
private fun DialogueModifierPerte(viewModel: FabricationAlimentViewModel, nutriment: String, onDismiss: () -> Unit) {
    val profil by viewModel.profil.collectAsState()
    val bibliographie by viewModel.bibliographie.collectAsState()
    val origine = remember(nutriment) { viewModel.cinetiqueDe(nutriment) }
    // Une perte encore calculée s'ouvre sur la saisie de sa valeur : c'est ce que le crayon demande
    val ouverture = remember(nutriment) {
        if (origine.mode == ModePerte.CALCULEE) origine.enPerteTotale(profil) else origine
    }
    var saisie by remember(nutriment) { mutableStateOf(ouverture) }
    DialogueAdaptatif(
        titre = translate("fabrication.modifierPerteTitre", nomNutriment(nutriment)),
        onDismiss = onDismiss,
        boutons = {
            BoutonsDialogue(
                translate("fabrication.appliquerPerte"),
                actif = saisie.valable && saisie != ouverture && saisie != origine,
                onDismiss
            ) {
                viewModel.appliquerPerte(saisie)
                onDismiss()
            }
        }
    ) {
        EditeurPerte(saisie, profil, bibliographie, nutriment) { transformation -> saisie = transformation(saisie) }
    }
}
