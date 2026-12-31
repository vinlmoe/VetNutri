package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.Calage
import fr.vetbrain.vetnutri_mp.Data.ComparaisonMesures
import fr.vetbrain.vetnutri_mp.Data.CompositionProduit
import fr.vetbrain.vetnutri_mp.Data.EtapeFabrication
import fr.vetbrain.vetnutri_mp.Data.FormeEmballage
import fr.vetbrain.vetnutri_mp.Data.MESURES_MINIMUM
import fr.vetbrain.vetnutri_mp.Data.MilieuEchange
import fr.vetbrain.vetnutri_mp.Data.Penetration
import fr.vetbrain.vetnutri_mp.Data.ProprietesThermiques
import fr.vetbrain.vetnutri_mp.Data.TypeEtape
import fr.vetbrain.vetnutri_mp.Data.cibleCongelation
import fr.vetbrain.vetnutri_mp.Data.lireMesures
import fr.vetbrain.vetnutri_mp.Data.milieuCourant
import fr.vetbrain.vetnutri_mp.Data.proprietesThermiques
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import kotlin.math.abs
import kotlin.math.ln
import kotlinx.coroutines.delay

/** Réglages de l'étape [e] tirés de l'emballage, ou de relevés faits dans l'atelier. */
@Composable
internal fun OutilsPenetration(viewModel: FabricationAlimentViewModel, e: EtapeFabrication, cle: String) {
    var emballage by remember(cle) { mutableStateOf(false) }
    var calage by remember(cle) { mutableStateOf(false) }
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 0.dp) {
        OutlinedButton(onClick = { emballage = true }) {
            Text(translate("fabrication.emballage.ouvrir"), fontSize = 12.sp)
        }
        // Une congélation se règle par son temps : la glace impose son rythme au cœur
        if (!e.gele) OutlinedButton(onClick = { calage = true }) {
            Text(translate("fabrication.calage.ouvrir"), fontSize = 12.sp)
        }
    }
    if (emballage) DialogueEmballage(viewModel, e) { emballage = false }
    if (calage) DialogueCalage(viewModel, e) { calage = false }
}

/** « Appliquer » un réglage calculé, puis fermer. */
@Composable
private fun BoutonsReglage(actif: Boolean, onDismiss: () -> Unit, onAppliquer: () -> Unit) =
    BoutonsDialogue(translate("fabrication.reglage.appliquer"), actif, onDismiss) {
        onAppliquer()
        onDismiss()
    }

/** Inertie et retard d'une étape, et du refroidissement qui la suit, d'après la forme et la taille de l'emballage. */
@Composable
private fun DialogueEmballage(viewModel: FabricationAlimentViewModel, e: EtapeFabrication, onDismiss: () -> Unit) {
    val parametres by viewModel.parametres.collectAsState()
    val suivante = parametres.procede.etapes.let { l -> l.getOrNull(l.indexOfFirst { it.id == e.id } + 1) }
        ?.takeIf { it.type == TypeEtape.REFROIDISSEMENT }
    val produit = remember { viewModel.produitAEtape(e.id) }
    var forme by remember { mutableStateOf(FormeEmballage.BOITE) }
    val dimensions = remember { mutableStateMapOf<Pair<FormeEmballage, Int>, Double>() }
    var humidite by remember { mutableStateOf(produit.composition.eau) }
    // Null : le milieu courant de l'étape pour cette forme
    var milieu by remember { mutableStateOf<MilieuEchange?>(null) }
    var milieuSuivant by remember { mutableStateOf(MilieuEchange.EAU) }
    var aussiLaSuivante by remember { mutableStateOf(true) }
    val choisi = milieu ?: milieuCourant(e.type, forme)
    val saisies = List(forme.dimensions) { dimensions[forme to it] ?: Double.NaN }
    val composition = remember(humidite) {
        if (humidite in CompositionProduit.HUMIDITES_ACCEPTEES) produit.composition.avecHumidite(humidite) else null
    }

    fun penetration(etape: EtapeFabrication, m: MilieuEchange): Penetration? =
        composition?.let { viewModel.penetrationEtape(etape.id, forme, saisies, it, m) }
    val chauffage = remember(forme, saisies, composition, choisi) { penetration(e, choisi) }
    val froid = remember(forme, saisies, composition, milieuSuivant, suivante) {
        suivante?.let { penetration(it, milieuSuivant) }
    }

    DialogueAdaptatif(
        titre = translate("fabrication.emballage.titre"),
        onDismiss = onDismiss,
        boutons = {
            BoutonsReglage(chauffage != null, onDismiss) {
                viewModel.reglerPenetration(buildMap {
                    chauffage?.let { put(e.id, it) }
                    if (suivante != null && aussiLaSuivante) froid?.let { put(suivante.id, it) }
                })
            }
        }
    ) {
        Aide(translate("fabrication.emballage.aide"))
        FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
            FormeEmballage.entries.forEach { f ->
                PuceFiltre(translate("fabrication.emballage.${f.name}"), forme == f, { forme = f })
            }
        }
        repeat(forme.dimensions) { i ->
            val cle = forme to i
            ChampMesure(
                translate("fabrication.emballage.${forme.name}.$i"), dimensions[cle], cle, Modifier.fillMaxWidth()
            ) { v -> dimensions[cle] = v ?: Double.NaN }
        }
        ChampMesure(
            translate("fabrication.emballage.humidite"), humidite, "humidite", Modifier.fillMaxWidth(),
            invalide = composition == null
        ) { v -> humidite = v ?: Double.NaN }
        Aide(origineComposition(produit, composition?.let { proprietesThermiques(it, e.consigne) }))
        ChoixMilieu(e, choisi) { milieu = it }
        if (chauffage != null) ValeursPenetration(chauffage)
        chauffage?.congelation?.let {
            Text(
                translate(
                    "fabrication.emballage.congelation",
                    nombreCourt(cibleCongelation(e.consigne), 0), nombreCourt(it, 0)
                ),
                fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
        if (suivante != null) {
            LigneACocher(
                translate("fabrication.emballage.suivante", nomEtape(suivante)), aussiLaSuivante,
                { aussiLaSuivante = it }, Modifier.fillMaxWidth(), taille = 13.sp
            )
            if (aussiLaSuivante) {
                ChoixMilieu(suivante, milieuSuivant) { milieuSuivant = it }
                if (froid != null) ValeursPenetration(froid)
            }
        }
        Aide(translate("fabrication.emballage.milieuAide"))
        Bandeau(translate("fabrication.emballage.limite"), VetNutriColors.Avertissement, Icons.Default.Info)
    }
}

/** D'où vient la composition du produit, et les propriétés thermiques qui en découlent. */
private fun origineComposition(
    produit: FabricationAlimentViewModel.ProduitEtape,
    proprietes: ProprietesThermiques?
): String = listOfNotNull(
    translate(
        if (produit.calculee) "fabrication.emballage.compositionCalculee" else "fabrication.emballage.compositionType"
    ),
    proprietes?.let {
        translate(
            "fabrication.emballage.proprietes", nombreCourt(it.diffusivite * 1e7, 2), nombreCourt(it.conductivite, 2)
        )
    }
).joinToString(" ")

/** Ce qui entoure l'emballage pendant une étape, de l'échange le plus fort au plus faible. */
@Composable
private fun ChoixMilieu(etape: EtapeFabrication, milieu: MilieuEchange, onChoix: (MilieuEchange) -> Unit) {
    Text(translate("fabrication.emballage.milieu", nomEtape(etape)), fontSize = 13.sp)
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        MilieuEchange.entries.filter { it != MilieuEchange.VAPEUR || etape.type != TypeEtape.REFROIDISSEMENT }
            .forEach { m ->
                PuceFiltre(translate("fabrication.emballage.milieu.${m.name}"), milieu == m, { onChoix(m) })
            }
    }
}

/** Inertie (min), facteur de retard, et temps pour diviser par dix l'écart au milieu (min). */
private fun texteReglage(inertie: Double, retard: Double): String =
    translate(
        "fabrication.reglage.valeurs",
        nombreCourt(inertie, 1), nombreCourt(retard, 2), nombreCourt(inertie * ln(10.0), 1)
    )

@Composable
private fun ValeursPenetration(p: Penetration) =
    Text(texteReglage(p.inertie, p.retard), fontSize = 14.sp, fontWeight = FontWeight.Bold)

/** Inertie et retard qui rejoignent au mieux des températures mesurées au cœur du produit. */
@Composable
private fun DialogueCalage(viewModel: FabricationAlimentViewModel, e: EtapeFabrication, onDismiss: () -> Unit) {
    val origine = remember { viewModel.parametres.value.procede }
    val dejaLa = origine.etapeMesures == e.id && origine.mesures.isNotEmpty()
    var texte by remember {
        mutableStateOf(
            if (dejaLa) origine.mesures.joinToString("\n") {
                "${nombreCourt(it.temps, 3)} ; ${nombreCourt(it.temperature, 2)}"
            }
            else ""
        )
    }
    val lecture = remember(texte) { lireMesures(texte) }
    var calage by remember { mutableStateOf<Calage?>(null) }
    var calcule by remember { mutableStateOf(false) }
    LaunchedEffect(lecture) {
        calcule = false
        // Laisse finir la frappe
        delay(300)
        calage = if (lecture.mesures.size >= MESURES_MINIMUM) viewModel.caler(e.id, lecture.mesures) else null
        calcule = true
    }

    DialogueAdaptatif(
        titre = translate("fabrication.calage.titre", nomEtape(e)),
        onDismiss = onDismiss,
        boutons = {
            if (dejaLa) TextButton(onClick = {
                viewModel.retirerMesures()
                onDismiss()
            }) { Text(translate("fabrication.calage.retirer"), color = MaterialTheme.colors.error) }
            BoutonsReglage(calcule && calage != null, onDismiss) { calage?.let { viewModel.appliquerCalage(it) } }
        }
    ) {
        Aide(translate("fabrication.calage.aide"))
        ChampTexte(
            value = texte,
            onValueChange = { texte = it },
            label = { Text(translate("fabrication.calage.saisie")) },
            placeholder = { Text("0 ; 30,3\n5 ; 45,5\n10 ; 76,8") },
            modifier = Modifier.fillMaxWidth().height(180.dp)
        )
        val ignorees = lecture.lignesIgnorees
        Text(
            translate("fabrication.calage.lues", lecture.mesures.size.toString()) +
                if (ignorees > 0) " " + translate("fabrication.calage.ignorees", ignorees.toString()) else "",
            fontSize = 12.sp, color = if (ignorees > 0) VetNutriColors.Avertissement else couleurDiscrete()
        )
        val c = calage
        when {
            !calcule || lecture.mesures.isEmpty() -> Unit
            c == null -> LigneEtat(
                Icons.Default.Warning,
                translate("fabrication.calage.impossible", MESURES_MINIMUM.toString()),
                VetNutriColors.Avertissement
            )
            else -> ResultatCalage(c)
        }
    }
}

/** Réglages trouvés, écart aux mesures, et température d'entrée si elle ne colle pas au calcul. */
@Composable
private fun ResultatCalage(c: Calage) {
    c.etapesReglees.forEach { e ->
        Text(
            nomEtape(e) + deuxPoints() + " " + texteReglage(e.inertie, e.retard),
            fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
    Text(resumeComparaison(c.comparaison), fontSize = 13.sp)
    c.entreeMesuree?.takeIf { abs(it - c.entreeCalculee) > 3.0 }?.let {
        LigneEtat(
            Icons.Default.Warning,
            translate("fabrication.calage.entree", nombreCourt(it, 1), nombreCourt(c.entreeCalculee, 1)),
            VetNutriColors.Avertissement
        )
    }
}

/** « Écart moyen de 0,6 °C ; F0 mesuré 11,3 min, calculé 12,3 min ». */
internal fun resumeComparaison(c: ComparaisonMesures): String {
    val ecart = translate("fabrication.calage.ecart", nombreCourt(c.ecart, 1))
    if (c.effetMesure < 0.05 && c.effetCalcule < 0.05) return ecart
    return ecart + " " +
        translate(
            "fabrication.calage.effets", c.effet.name, nombreCourt(c.effetMesure, 1), nombreCourt(c.effetCalcule, 1)
        )
}
