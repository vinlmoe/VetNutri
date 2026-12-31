package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ErreurEtape
import fr.vetbrain.vetnutri_mp.Data.EtapeFabrication
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ProcedeType
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Data.TypeEtape
import fr.vetbrain.vetnutri_mp.Data.erreursEtape
import fr.vetbrain.vetnutri_mp.Data.rangEtape
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape

/** Ce que montre l'éditeur sous la ligne de fabrication, en plus des étapes (par identifiant). */
private const val DEPART = "depart"
private const val CONSERVATION = "conservation"

/** Troisième étape : procédé, conservation et pertes à la chaleur, avec les courbes qui en résultent. */
@Composable
internal fun EtapeProcede(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, largeur: Dp) {
    val revision by viewModel.revision.collectAsState()
    val profil by viewModel.profil.collectAsState()
    if (largeur >= AppSizes.breakpointWideScreen) ProcedeCoteACote(viewModel, p, profil, revision)
    else ProcedeEnColonne(viewModel, p, profil, revision)
}

/** Grand écran : la ligne de fabrication, puis les réglages du bloc choisi à côté des courbes. */
@Composable
private fun ProcedeCoteACote(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    profil: ProfilThermique?,
    revision: Int
) {
    val etapes = p.procede.etapes
    val temperatures = remember(p.procede) { viewModel.temperaturesEtapes(p.procede) }
    // Au départ, l'étape la plus chaude : c'est elle qui décide des pertes et des bactéries
    val plusChaude = etapes.getOrNull(temperatures.indices.maxByOrNull { temperatures[it] } ?: 0)?.id ?: DEPART
    var choix by remember { mutableStateOf(plusChaude) }
    val choisie = choix.takeIf { c -> c == DEPART || c == CONSERVATION || etapes.any { it.id == c } } ?: plusChaude
    // Retenue : l'étape ouverte ne change pas sous les doigts quand sa température baisse
    LaunchedEffect(choisie) { choix = choisie }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp)) {
            Panneau {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ChoixProcedeType(viewModel, p) }
                    BoutonAjouterEtape(viewModel) { choix = it }
                }
                LigneFabrication(p, temperatures, choisie) { choix = it }
                Aide(translate("fabrication.ligne.aide"))
            }
        }
        Spacer(Modifier.height(10.dp))
        DeuxPanneaux(
            true, 0.4f,
            gauche = {
                Panneau {
                    when (choisie) {
                        DEPART -> {
                            TitreSection(translate("fabrication.ligne.depart"))
                            TemperatureInitiale(viewModel, p, revision)
                        }
                        CONSERVATION -> ReglageConservation(viewModel, p, revision)
                        else -> etapes.indexOfFirst { it.id == choisie }.takeIf { it >= 0 }?.let { rang ->
                            TitreSection("${rang + 1}. ${nomEtape(etapes[rang])}")
                            EditeurEtape(viewModel, etapes[rang], rang, etapes.lastIndex, revision)
                        }
                    }
                }
                PertesChaleur(viewModel, p)
            },
            droite = { CourbesFabrication(p, profil) }
        )
    }
}

/** Petit écran : les réglages ou les courbes. */
@Composable
private fun ProcedeEnColonne(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    profil: ProfilThermique?,
    revision: Int
) {
    var courbes by remember { mutableStateOf(false) }
    ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
            PuceFiltre(translate("fabrication.procede.reglages"), !courbes, { courbes = false })
            PuceFiltre(translate("fabrication.procede.courbes"), courbes, { courbes = true })
        }
        if (courbes) CourbesFabrication(p, profil)
        else {
            Panneau {
                ChoixProcedeType(viewModel, p)
                TitreSection(translate("fabrication.etapes"), aide = translate("fabrication.etapesAide"))
                TemperatureInitiale(viewModel, p, revision)
                EtapesEnListe(viewModel, p, revision)
                ListeTypesEtape(null, translate("fabrication.ajouterEtape")) { viewModel.ajouterEtape(it) }
            }
            Panneau { ReglageConservation(viewModel, p, revision) }
            PertesChaleur(viewModel, p)
        }
    }
}

@Composable
private fun TemperatureInitiale(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, revision: Int) =
    ChampMesure(
        translate("fabrication.temperatureInitiale"), p.procede.temperatureInitiale, revision, Modifier.fillMaxWidth()
    ) { viewModel.modifierTemperatureInitiale(it ?: Double.NaN) }

/** Procédés types ; en choisir un demande confirmation si celui de l'écran a été réglé à la main. */
@Composable
private fun ChoixProcedeType(viewModel: FabricationAlimentViewModel, p: ParametresFabrication) {
    var aRemplacer by remember { mutableStateOf<ProcedeType?>(null) }
    val intact = remember(p.procede) { viewModel.procedeIntact(p.procede) }
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        ProcedeType.entries.forEach { t ->
            PuceFiltre(translate("fabrication.procede.${t.name}"), intact == t, {
                if (intact != null || p.procede.etapes.isEmpty()) viewModel.choisirProcede(t) else aRemplacer = t
            })
        }
    }
    aRemplacer?.let { t ->
        ConfirmDialog(
            title = translate("fabrication.remplacerProcede"),
            message = translate("fabrication.remplacerProcedeTexte", translate("fabrication.procede.${t.name}")),
            confirmText = translate("fabrication.remplacer"),
            onConfirm = {
                aRemplacer = null
                viewModel.choisirProcede(t)
            },
            onDismiss = { aRemplacer = null }
        )
    }
}

/** Un bloc de la ligne de fabrication ; [temperature] NaN : inconnue, ou sans objet. */
private class BlocFabrication(
    val id: String,
    val titre: String,
    val detail: String,
    val temperature: Double,
    val erreur: Boolean,
    val numero: Int? = null,
    val entrees: String? = null
)

/** De l'arrivée des matières au stockage ; [temperatures] : la plus haute du produit dans chaque étape. */
private fun blocsFabrication(p: ParametresFabrication, temperatures: List<Double>): List<BlocFabrication> {
    val entrees = p.matieres.groupingBy { p.rangEtape(it) }.eachCount()
    val depart = p.procede.temperatureInitiale
    val stockage = p.conservation
    return buildList {
        add(BlocFabrication(DEPART, translate("fabrication.ligne.depart"), "", depart, erreur = !depart.isFinite()))
        p.procede.etapes.forEachIndexed { i, e ->
            add(
                BlocFabrication(
                    e.id, nomEtape(e), "${nombreCourt(e.consigne, 1)} °C, ${nombreCourt(e.dureeTotale, 1)} min",
                    temperatures.getOrNull(i) ?: Double.NaN,
                    erreur = erreursEtape(e).isNotEmpty(),
                    numero = i + 1,
                    entrees = entrees[i]?.let {
                        translate(
                            if (it == 1) "fabrication.ligne.uneMatiere" else "fabrication.ligne.matieres", it.toString()
                        )
                    }
                )
            )
        }
        add(
            BlocFabrication(
                CONSERVATION, translate("fabrication.conservation.titre"),
                if (stockage.agit) translate("fabrication.ligne.stockage", nombreCourt(stockage.mois, 1))
                else translate("fabrication.ligne.sansStockage"),
                if (stockage.agit) stockage.temperature else Double.NaN,
                erreur = !stockage.valable
            )
        )
    }
}

private val largeurMinBloc = 122.dp
private val espaceBlocs = 14.dp

/**
 * La ligne de fabrication, de l'arrivée des matières au stockage. Le bandeau d'une étape porte la
 * température atteinte par le produit, et sa couleur ; toucher une étape ouvre ses réglages.
 */
@Composable
private fun LigneFabrication(
    p: ParametresFabrication,
    temperatures: List<Double>,
    choisie: String,
    onChoix: (String) -> Unit
) {
    val blocs = blocsFabrication(p, temperatures)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Toute la ligne d'un seul tenant tant que les noms restent lisibles, sinon sur plusieurs rangées
        val parRangee = ((maxWidth + espaceBlocs) / (largeurMinBloc + espaceBlocs)).toInt().coerceIn(1, blocs.size)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocs.chunked(parRangee).forEach { rangee ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    rangee.forEachIndexed { i, bloc ->
                        if (i > 0) Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = couleurDiscrete(),
                            modifier = Modifier.size(espaceBlocs)
                        )
                        BlocLigne(bloc, choisie == bloc.id, Modifier.weight(1f)) { onChoix(bloc.id) }
                    }
                    repeat(parRangee - rangee.size) {
                        Spacer(Modifier.width(espaceBlocs))
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Dessin d'un [bloc] : bandeau de chaleur, puis nom, réglages et matières qui entrent. */
@Composable
private fun BlocLigne(bloc: BlocFabrication, choisi: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val forme = RoundedCornerShape(6.dp)
    val chaud = bloc.temperature.isFinite()
    val teinte = if (chaud) teinteChaleur(bloc.temperature) else VetNutriColors.Filet
    val encre = if (teinte.luminance() < 0.2f) Color.White else MaterialTheme.colors.onSurface
    val filet = when {
        bloc.erreur -> MaterialTheme.colors.error
        choisi -> VetNutriColors.Primary
        else -> VetNutriColors.Filet
    }
    Column(
        modifier.height(94.dp).clip(forme)
            .background(if (choisi) VetNutriColors.Primary.copy(alpha = 0.1f) else MaterialTheme.colors.surface)
            .border(if (choisi) 2.dp else 1.dp, filet, forme)
            .selectable(selected = choisi, role = Role.Tab, onClick = onClick)
    ) {
        Row(
            Modifier.fillMaxWidth().height(24.dp).background(teinte).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                bloc.numero?.toString() ?: "",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = encre, modifier = Modifier.weight(1f)
            )
            if (chaud) Text("${nombreCourt(bloc.temperature, 0)} °C", fontSize = 13.sp, color = encre)
        }
        Column(Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
            Text(
                bloc.titre,
                fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            LigneDetail(bloc.detail, couleurDiscrete())
            if (bloc.entrees != null) LigneDetail(bloc.entrees, VetNutriColors.PrimaryVariant)
        }
    }
}

@Composable
private fun LigneDetail(texte: String, couleur: Color) =
    Text(texte, fontSize = 11.sp, color = couleur, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** À côté des procédés types : la liste des étapes possibles, l'étape ajoutée s'ouvre aussitôt. */
@Composable
private fun BoutonAjouterEtape(viewModel: FabricationAlimentViewModel, onAjoutee: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { menu = true }) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(translate("fabrication.ajouterEtape"), fontSize = 14.sp)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            TypeEtape.entries.forEach { t ->
                DropdownMenuItem(onClick = {
                    menu = false
                    viewModel.ajouterEtape(t)
                    viewModel.parametres.value.procede.etapes.lastOrNull()?.let { onAjoutee(it.id) }
                }) { Text(translate("fabrication.etape.${t.name}"), fontSize = 14.sp) }
            }
        }
    }
}

/** Liste déroulante des types d'étape. */
@Composable
private fun ListeTypesEtape(choisi: TypeEtape?, libelle: String, onChoix: (TypeEtape) -> Unit) = DropdownField(
    label = libelle,
    selectedValue = choisi,
    options = TypeEtape.entries,
    onValueChange = onChoix,
    valueToString = { translate("fabrication.etape.${it.name}") },
    modifier = Modifier.fillMaxWidth()
)

/** Petit écran : les étapes l'une sous l'autre, chacune s'ouvre sur place. */
@Composable
private fun EtapesEnListe(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, revision: Int) {
    var ouverte by remember { mutableStateOf<String?>(null) }
    val temperatures = remember(p.procede) { viewModel.temperaturesEtapes(p.procede) }
    p.procede.etapes.forEachIndexed { i, e ->
        CarteEtape(e, i + 1, temperatures.getOrNull(i), ouverte == e.id, {
            ouverte = if (ouverte == e.id) null else e.id
        }) { EditeurEtape(viewModel, e, i, p.procede.etapes.lastIndex, revision) }
    }
}

/** Résumé d'une étape sur un petit écran ; dépliée, elle montre ses [reglages]. */
@Composable
private fun CarteEtape(
    e: EtapeFabrication,
    numero: Int,
    temperature: Double?,
    ouverte: Boolean,
    onBasculer: () -> Unit,
    reglages: @Composable () -> Unit
) {
    CarteFilet(erreursEtape(e).isEmpty()) {
        Column {
            Box(
                Modifier.fillMaxWidth().height(6.dp)
                    .background(temperature?.let(::teinteChaleur) ?: GrisNonEvaluable)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onBasculer)
                    .padding(start = 10.dp, top = 6.dp, bottom = 6.dp)
            ) {
                NumeroEtape(numero)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(nomEtape(e), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        listOfNotNull(
                            "${nombreCourt(e.consigne, 1)} °C",
                            "${nombreCourt(e.dureeTotale, 1)} min",
                            e.humiditeSortie?.let { translate("fabrication.humiditeValeur", nombreCourt(it, 1)) }
                        ).joinToString(", "),
                        fontSize = 11.sp, color = couleurDiscrete()
                    )
                }
                IconeDepli(ouverte, Modifier.padding(end = 8.dp))
            }
            if (!ouverte) return@Column
            Divider()
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { reglages() }
        }
    }
}

/** Réglages d'une étape : type, température, durées, inertie, humidité, emballage et relevés. */
@Composable
private fun EditeurEtape(
    viewModel: FabricationAlimentViewModel,
    e: EtapeFabrication,
    rang: Int,
    dernier: Int,
    revision: Int
) {
    val erreurs = erreursEtape(e)
    val cle = "${e.id}-$revision"
    fun modifier(transformation: (EtapeFabrication) -> EtapeFabrication) = viewModel.modifierEtape(e.id, transformation)

    ListeTypesEtape(e.type, translate("fabrication.etapeType")) { t -> modifier { it.copy(type = t) } }
    var nom by remember(cle) { mutableStateOf(e.nom) }
    ChampTexte(
        value = nom,
        onValueChange = {
            nom = it
            modifier { etape -> etape.copy(nom = it) }
        },
        label = { Text(translate("fabrication.etapeNom"), fontSize = 11.sp) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
        modifier = Modifier.fillMaxWidth()
    )
    @Composable
    fun RowScope.grandeur(
        libelle: String,
        valeur: Double,
        erreur: ErreurEtape,
        changer: (EtapeFabrication, Double) -> EtapeFabrication
    ) = ChampMesure(libelle, valeur, cle, Modifier.weight(1f), invalide = erreur in erreurs) { v ->
        modifier { changer(it, v ?: Double.NaN) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        grandeur(translate("fabrication.consigne"), e.consigne, ErreurEtape.CONSIGNE) { x, v -> x.copy(consigne = v) }
        grandeur(translate("fabrication.montee"), e.montee, ErreurEtape.DUREE) { x, v -> x.copy(montee = v) }
        grandeur(translate("fabrication.palier"), e.duree, ErreurEtape.DUREE) { x, v -> x.copy(duree = v) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        grandeur(translate("fabrication.inertie"), e.inertie, ErreurEtape.INERTIE) { x, v -> x.copy(inertie = v) }
        grandeur(translate("fabrication.retard"), e.retard, ErreurEtape.RETARD) { x, v -> x.copy(retard = v) }
        if (e.type.ajouteEau || e.type.retireEau || e.humiditeSortie != null) ChampMesure(
            translate("fabrication.humiditeSortie"), e.humiditeSortie, cle, Modifier.weight(1f),
            facultatif = true, invalide = ErreurEtape.HUMIDITE in erreurs
        ) { v -> modifier { it.copy(humiditeSortie = v) } }
    }
    if (e.gele) ChampMesure(
        translate("fabrication.tempsCongelation"), e.tempsCongelation, cle, Modifier.fillMaxWidth(),
        facultatif = true, invalide = ErreurEtape.CONGELATION in erreurs
    ) { v -> modifier { it.copy(tempsCongelation = v) } }
    Aide(translate(if (e.gele) "fabrication.congelationAide" else "fabrication.inertieAide"))
    OutilsPenetration(viewModel, e, cle)
    erreurs.forEach {
        Text(translate("fabrication.erreurEtape.${it.name}"), fontSize = 11.sp, color = MaterialTheme.colors.error)
    }
    ActionsEtape(viewModel, e.id, monter = rang > 0, descendre = rang < dernier)
}

/** Déplacer ou retirer l'étape [id]. */
@Composable
private fun ActionsEtape(viewModel: FabricationAlimentViewModel, id: String, monter: Boolean, descendre: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { viewModel.deplacerEtape(id, -1) }, enabled = monter) {
            Icon(Icons.Default.ArrowUpward, contentDescription = translate("fabrication.monterEtape"))
        }
        IconButton(onClick = { viewModel.deplacerEtape(id, 1) }, enabled = descendre) {
            Icon(Icons.Default.ArrowDownward, contentDescription = translate("fabrication.descendreEtape"))
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { viewModel.retirerEtape(id) }) {
            Text(translate("fabrication.retirerEtape"), fontSize = 12.sp, color = MaterialTheme.colors.error)
        }
    }
}
