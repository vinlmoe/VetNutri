package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ActiviteEau
import fr.vetbrain.vetnutri_mp.Data.ConservationProduit
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.TeneurProduit
import fr.vetbrain.vetnutri_mp.Data.VitesseConservation
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.nombreSignificatif

/** Durée et température de stockage au bout desquelles les minimums doivent encore être couverts. */
@Composable
internal fun ReglageConservation(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, revision: Int) {
    val c = p.conservation
    fun modifier(transformation: (ConservationProduit) -> ConservationProduit) =
        viewModel.modifier { it.copy(conservation = transformation(it.conservation)) }
    TitreSection(translate("fabrication.conservation.titre"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChampMesure(
            translate("fabrication.conservation.mois"), c.mois, revision, Modifier.weight(1f),
            invalide = c.mois !in ConservationProduit.MOIS_ACCEPTES
        ) { v -> modifier { it.copy(mois = v ?: Double.NaN) } }
        ChampMesure(
            translate("fabrication.conservation.temperature"), c.temperature, revision, Modifier.weight(1f),
            invalide = c.temperature !in ConservationProduit.TEMPERATURES_ACCEPTEES
        ) { v -> modifier { it.copy(temperature = v ?: Double.NaN) } }
    }
    Aide(translate("fabrication.conservation.aide"))
}

/** Ce qui reste des vitamines à la fin du stockage, et l'activité de l'eau d'un produit sec. */
@Composable
internal fun CarteConservation(r: ResultatFabrication) {
    r.activiteEau?.let { a ->
        val sur = a.moyenne <= ActiviteEau.SEUIL_SUR
        CarteResultat(translate("fabrication.activiteEau.titre"), translate("fabrication.activiteEau.aide")) {
            LigneEtat(
                iconeConformite(sur),
                translate(
                    "fabrication.activiteEau.valeur",
                    nombreCourt(a.moyenne, 2), nombreCourt(a.minimum, 2), nombreCourt(a.maximum, 2),
                    nombreCourt(r.humidite, 1)
                ),
                if (sur) VetNutriColors.Conforme else VetNutriColors.Avertissement
            )
        }
    }
    val c = r.configuration.conservation
    if (!c.agit) return
    CarteResultat(
        translate("fabrication.conservation.resultat", nombreCourt(c.mois, 1), nombreCourt(c.temperature, 0)),
        translate("fabrication.conservation.resultatAide")
    ) {
        r.teneurs.filter { VitesseConservation.pour(it.nutriment.label) != null && it.sansPerte > 0.0 }
            .sortedBy { it.retentionConservation }.forEach { TeneurConservee(it) }
    }
}

/** Part d'une vitamine encore là à la fin du stockage, et ses teneurs avant et après. */
@Composable
private fun TeneurConservee(t: TeneurProduit) {
    val unite = t.nutriment.ue.symbole
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row {
            Text(nomNutriment(t.nutriment.label), fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(
                pourcent(nombreCourt(t.retentionConservation * 100.0, 0)), fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        BarreGrandeur(t.retentionConservation.toFloat())
        Text(
            translate(
                "fabrication.conservation.teneurs",
                "${nombreSignificatif(t.valeur)} $unite", "${nombreSignificatif(t.enFinDeConservation)} $unite"
            ),
            fontSize = 11.sp, color = couleurDiscrete()
        )
    }
}
