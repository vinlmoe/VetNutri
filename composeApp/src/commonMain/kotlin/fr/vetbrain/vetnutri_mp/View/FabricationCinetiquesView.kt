package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CinetiqueNutriment
import fr.vetbrain.vetnutri_mp.Data.FiabiliteCinetique
import fr.vetbrain.vetnutri_mp.Data.ModePerte
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment

/** Constantes des pertes : repliées, elles ne se touchent qu'avec un dosage ou une autre publication. */
@Composable
internal fun PertesChaleur(viewModel: FabricationAlimentViewModel, p: ParametresFabrication) {
    var ouvert by remember { mutableStateOf(false) }
    Panneau {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { ouvert = !ouvert }
        ) {
            Column(Modifier.weight(1f)) {
                TitreSection(
                    translate("fabrication.pertes"),
                    aide = translate("fabrication.pertesResume", p.cinetiques.count { it.active }.toString())
                )
            }
            IconeDepli(ouvert)
        }
        if (ouvert) Cinetiques(viewModel, p)
    }
}

/** Une carte par nutriment sensible à la chaleur, et de quoi en ajouter ou tout rétablir. */
@Composable
private fun Cinetiques(viewModel: FabricationAlimentViewModel, p: ParametresFabrication) {
    val revision by viewModel.revision.collectAsState()
    val bibliographie by viewModel.bibliographie.collectAsState()
    val profil by viewModel.profil.collectAsState()
    var ouverte by remember { mutableStateOf<String?>(null) }

    Aide(translate("fabrication.pertesAide"))
    Bandeau(translate("fabrication.pertesLimites"), VetNutriColors.Avertissement, Icons.Default.Warning)
    p.cinetiques.forEach { c ->
        fun modifier(transformation: (CinetiqueNutriment) -> CinetiqueNutriment) =
            viewModel.modifierCinetique(c.nutriment, transformation)
        CarteCinetique(
            c, ouverte == c.nutriment,
            onBasculer = { ouverte = if (ouverte == c.nutriment) null else c.nutriment },
            onActiver = { active -> modifier { it.copy(active = active) } }
        ) {
            EditeurPerte(c, profil, bibliographie, "${c.nutriment}-$revision", ::modifier)
            TextButton(onClick = { viewModel.retirerCinetique(c.nutriment) }) {
                Text(translate("commun.retirer"), fontSize = 12.sp, color = MaterialTheme.colors.error)
            }
        }
    }
    val presents = p.cinetiques.map { it.nutriment }.toSet()
    DropdownField(
        label = translate("fabrication.ajouterNutriment"),
        selectedValue = null,
        options = remember(presents) {
            NutrientResolver.getAllNutrientLabels().mapNotNull { NutrientResolver.AllNutrientResolver(it) }
                .filter { it.label !in presents && CinetiqueNutriment.perteModifiable(it) }
                .distinctBy { it.label }.sortedBy { nomTraduitNutriment(it) }
        },
        onValueChange = {
            viewModel.ajouterCinetique(it)
            ouverte = it.label
        },
        valueToString = { nomTraduitNutriment(it) },
        modifier = Modifier.fillMaxWidth()
    )
    TextButton(
        onClick = { viewModel.retablirCinetiques() },
        enabled = p.cinetiques != CinetiqueNutriment.PAR_DEFAUT
    ) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(translate("fabrication.retablirCinetiques"), fontSize = 12.sp)
    }
}

/** Pertes d'un nutriment, prises en compte ou non ; dépliée, la carte montre ses [reglages]. */
@Composable
private fun CarteCinetique(
    c: CinetiqueNutriment,
    ouverte: Boolean,
    onBasculer: () -> Unit,
    onActiver: (Boolean) -> Unit,
    reglages: @Composable () -> Unit
) {
    CarteFilet(c.valable) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onBasculer)
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        nomNutriment(c.nutriment),
                        fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (c.active) Color.Unspecified else couleurDiscrete()
                    )
                    Text(resumePerte(c), fontSize = 11.sp, color = couleurDiscrete())
                }
                Interrupteur(c.active, onActiver)
            }
            if (!ouverte) return@Column
            Divider()
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { reglages() }
        }
    }
}

/** « D 165 min à 121,1 °C, z 26 °C · extrusion −15 % · publiée », ou la perte saisie. */
private fun resumePerte(c: CinetiqueNutriment): String {
    val pertes =
        if (c.mode == ModePerte.TOTALE)
            listOf(translate("fabrication.parametre.PERTE.valeur", nombreCourt(c.perteTotale ?: Double.NaN, 1)))
        else listOfNotNull(
            if (c.perteSaisie) translate("fabrication.parametre.PERTE.etapes") else null,
            c.dReference?.let {
                translate(
                    "fabrication.dResume",
                    nombreCourt(it, 1), nombreCourt(c.temperatureReference, 1), nombreCourt(c.z, 1)
                )
            },
            c.perteExtrusion.takeIf { it > 0.0 }?.let { translate("fabrication.extrusionResume", nombreCourt(it, 0)) },
            c.pertePressage.takeIf { it > 0.0 }?.let { translate("fabrication.pressageResume", nombreCourt(it, 0)) },
            if (!c.agit) translate("fabrication.sansPerte") else null
        )
    return (pertes + translate("fabrication.fiabilite.${c.fiabilite.name}")).joinToString(" · ")
}

/** Part de [c] qui reste après chaque étape, même si sa perte n'est pas prise en compte. */
private fun retentions(c: CinetiqueNutriment, profil: ProfilThermique?): DoubleArray? =
    profil?.let { c.copy(active = true).retentions(it) }

/** La même cinétique, sa perte totale saisie d'abord égale à celle du calcul (vide sans procédé calculable). */
internal fun CinetiqueNutriment.enPerteTotale(profil: ProfilThermique?): CinetiqueNutriment = copy(
    mode = ModePerte.TOTALE,
    perteTotale = perteTotale
        ?: retentions(calculee(), profil)?.let { arrondirA(CinetiqueNutriment.perteCumulee(it), 1) }
)

/** Perte calculée, perte totale mesurée, ou pertes mesurées étape par étape ; [profil] null : procédé incomplet. */
@Composable
internal fun EditeurPerte(
    c: CinetiqueNutriment,
    profil: ProfilThermique?,
    bibliographie: List<BiblioRef>,
    cle: String,
    onModifier: ((CinetiqueNutriment) -> CinetiqueNutriment) -> Unit
) {
    val calculees = remember(c, profil) { retentions(c.calculee(), profil) }
    val utilisees = remember(c, profil) { retentions(c, profil) }

    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        ModePerte.entries.forEach { m ->
            PuceFiltre(translate("fabrication.modePerte.${m.name}"), c.mode == m, {
                onModifier { if (m == ModePerte.TOTALE) it.enPerteTotale(profil) else it.copy(mode = m) }
            })
        }
    }
    Aide(translate("fabrication.modePerte.${c.mode.name}.aide"))
    when (c.mode) {
        ModePerte.TOTALE -> ChampMesure(
            translate("fabrication.perteTotale"), c.perteTotale, "$cle-totale", Modifier.fillMaxWidth(),
            invalide = !c.valable
        ) { v -> onModifier { it.copy(perteTotale = v) } }
        ModePerte.PAR_ETAPE -> PertesParEtape(c, profil, calculees, cle, onModifier)
        ModePerte.CALCULEE -> Unit
    }
    // Des constantes illisibles empêchent aussi le calcul des étapes non saisies : elles restent corrigeables
    if (c.mode == ModePerte.CALCULEE || (c.mode == ModePerte.PAR_ETAPE && !c.constantesValables))
        ChampsConstantes(c, cle, onModifier)
    if (c.valable && calculees != null && utilisees != null) {
        fun perte(retentions: DoubleArray) = nombreCourt(CinetiqueNutriment.perteCumulee(retentions), 1)
        Text(
            translate("fabrication.perteBilan", perte(utilisees)) +
                if (c.perteSaisie && c.constantesValables)
                    " " + translate("fabrication.perteBilanCalcul", perte(calculees))
                else "",
            fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
    if (c.mode == ModePerte.CALCULEE && c.fiabilite != FiabiliteCinetique.SAISIE)
        Aide(translate("fabrication.fiabilite.${c.fiabilite.name}.aide"))
    OrigineConstantes(c, bibliographie, cle, onModifier)
}

/** Perte mesurée à chaque étape, à côté de celle que donne le calcul ([calculees] : parts restantes). */
@Composable
private fun PertesParEtape(
    c: CinetiqueNutriment,
    profil: ProfilThermique?,
    calculees: DoubleArray?,
    cle: String,
    onModifier: ((CinetiqueNutriment) -> CinetiqueNutriment) -> Unit
) {
    if (profil == null || calculees == null) {
        Text(translate("fabrication.erreur.etapeInvalide"), fontSize = 12.sp, color = MaterialTheme.colors.error)
        return
    }
    profil.etapes.forEachIndexed { i, etape ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${i + 1}. ${nomEtape(etape)}", fontSize = 13.sp)
                Text(
                    translate("fabrication.perteCalculee", nombreCourt((1.0 - calculees[i]) * 100.0, 1)),
                    fontSize = 11.sp, color = couleurDiscrete()
                )
            }
            val saisie = c.pertesEtapes[etape.id]
            ChampMesure(
                translate("fabrication.pertePourcent"), saisie, "$cle-${etape.id}", Modifier.width(120.dp),
                facultatif = true, invalide = saisie != null && saisie !in 0.0..100.0
            ) { v ->
                onModifier { x ->
                    x.copy(
                        pertesEtapes = if (v == null) x.pertesEtapes - etape.id
                        else x.pertesEtapes + (etape.id to v)
                    )
                }
            }
        }
    }
}

/** Constantes du calcul : D, z et température de référence, pertes de l'extrusion et du pressage. */
@Composable
private fun ChampsConstantes(
    c: CinetiqueNutriment,
    cle: String,
    onModifier: ((CinetiqueNutriment) -> CinetiqueNutriment) -> Unit
) {
    val invalide = !c.constantesValables
    @Composable
    fun RowScope.constante(
        libelle: String,
        valeur: Double,
        invalide: Boolean,
        changer: (CinetiqueNutriment, Double) -> CinetiqueNutriment
    ) = ChampMesure(libelle, valeur, cle, Modifier.weight(1f), invalide = invalide) { v ->
        onModifier { changer(it, v ?: Double.NaN) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChampMesure(
            translate("fabrication.d"), c.dReference, cle, Modifier.weight(1f), facultatif = true, invalide = invalide
        ) { v -> onModifier { it.copy(dReference = v) } }
        constante(translate("fabrication.tRef"), c.temperatureReference, false) { x, v ->
            x.copy(temperatureReference = v)
        }
        constante(translate("fabrication.z"), c.z, invalide) { x, v -> x.copy(z = v) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        constante(translate("fabrication.perteExtrusion"), c.perteExtrusion, invalide) { x, v ->
            x.copy(perteExtrusion = v)
        }
        constante(translate("fabrication.pertePressage"), c.pertePressage, invalide) { x, v ->
            x.copy(pertePressage = v)
        }
    }
    Aide(translate("fabrication.dAide"))
}
