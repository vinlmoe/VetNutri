package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ConformiteProfil
import fr.vetbrain.vetnutri_mp.Data.LigneRecette
import fr.vetbrain.vetnutri_mp.Data.ModeFormule
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.SeuilEvalue
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.EtapeAtelier
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import fr.vetbrain.vetnutri_mp.ViewModel.nombreSignificatif
import fr.vetbrain.vetnutri_mp.ViewModel.texte
import kotlinx.coroutines.launch

/** Ce que dit le résultat, rangé par question : quoi mélanger, comment, est-ce équilibré, est-ce sûr, selon qui. */
private enum class RubriqueResultat { FORMULE, FABRICATION, NUTRIMENTS, SECURITE, PUBLICATIONS }

/** Dernière étape : verdict, puis une rubrique au choix ; ou ce qui manque pour calculer. */
@Composable
internal fun ResultatsFabrication(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    problemes: Map<EtapeAtelier, List<String>>,
    onVersExploration: (AlimentEv) -> Unit,
    largeur: Dp
) {
    val resultat by viewModel.resultat.collectAsState()
    val parametresDuResultat by viewModel.parametresDuResultat.collectAsState()
    val enCours by viewModel.calculEnCours.collectAsState()
    var rubrique by remember { mutableStateOf(RubriqueResultat.FORMULE) }
    val r = resultat
    val manques = problemes.filterValues { it.isNotEmpty() }

    if (r == null) {
        ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            when {
                manques.isNotEmpty() -> ManquesAtelier(viewModel, p, manques)
                enCours -> CalculEnCours()
                else -> Button(onClick = { viewModel.lancerCalcul() }) { Text(translate("fabrication.calculer")) }
            }
        }
        return
    }
    val perime = parametresDuResultat != p
    val compact = largeur < AppSizes.breakpointCompact
    val entete: @Composable () -> Unit = {
        if (perime) {
            if (manques.isNotEmpty()) ManquesAtelier(viewModel, p, manques)
            else Bandeau(
                translate("multiration.parametresModifies"), VetNutriColors.Avertissement, Icons.Default.Warning,
                action = translate("multiration.recalculer") to { viewModel.lancerCalcul() }, actionActive = !enCours
            )
        }
        Verdict(viewModel, r, perime, compact, onVersExploration)
        OngletsResultat(rubrique) { rubrique = it }
    }
    val contenu: @Composable () -> Unit = { ContenuRubrique(viewModel, p, r, rubrique, largeur) }
    // Sur un téléphone, l'en-tête défile avec le reste : il prendrait la moitié de l'écran
    if (compact) ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        entete()
        key(rubrique) { contenu() }
    }
    else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        entete()
        key(rubrique) { ColonneDefilante(Modifier.weight(1f).padding(top = 10.dp)) { contenu() } }
    }
}

/** Onglets des rubriques. */
@Composable
private fun OngletsResultat(choisie: RubriqueResultat, onChoix: (RubriqueResultat) -> Unit) {
    AdaptiveTabRow(
        tabCount = RubriqueResultat.entries.size,
        selectedTabIndex = choisie.ordinal,
        backgroundColor = MaterialTheme.colors.surface,
        minTabWidth = 104.dp
    ) {
        RubriqueResultat.entries.forEach { rubrique ->
            Tab(
                selected = rubrique == choisie,
                onClick = { onChoix(rubrique) },
                selectedContentColor = VetNutriColors.Primary,
                unselectedContentColor = couleurDiscrete(),
                text = {
                    Text(
                        translate("fabrication.resultats.${rubrique.name.lowercase()}"),
                        fontSize = 14.sp, maxLines = 1, softWrap = false
                    )
                }
            )
        }
    }
}

/** Contenu d'une [rubrique] du résultat [r]. */
@Composable
private fun ContenuRubrique(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    r: ResultatFabrication,
    rubrique: RubriqueResultat,
    largeur: Dp
) {
    val profil by viewModel.profil.collectAsState()
    val large = largeur >= AppSizes.breakpointWideScreen
    when (rubrique) {
        RubriqueResultat.FORMULE ->
            DeuxColonnesOuUne(large, 0.58f, { OngletFormule(r) }, { PointsAVerifier(r) }, droiteDAbord = true)
        // Le procédé se lit sans attendre la formule : le diagramme et les courbes suivent la saisie
        RubriqueResultat.FABRICATION -> DeuxColonnesOuUne(
            largeur >= 1200.dp, 0.5f,
            { DiagrammeFabrication(p.procede, profil, r.takeIf { it.configuration.procede == p.procede }) },
            { CourbesFabrication(p, profil) }
        )
        RubriqueResultat.NUTRIMENTS -> DeuxColonnesOuUne(large, 0.5f, { OngletConformite(r) }, {
            OngletPertes(viewModel, r)
            CarteConservation(r)
        })
        RubriqueResultat.SECURITE -> OngletBacteries(viewModel, p, profil, r)
        RubriqueResultat.PUBLICATIONS -> OngletPublications(viewModel, p)
    }
}

/**
 * Deux colonnes dans une même page qui défile ; l'une sous l'autre faute de place ([droiteDAbord] :
 * la droite en tête).
 */
@Composable
private fun DeuxColonnesOuUne(
    cote: Boolean,
    partGauche: Float,
    gauche: @Composable () -> Unit,
    droite: @Composable () -> Unit,
    droiteDAbord: Boolean = false
) {
    val espacement = Arrangement.spacedBy(10.dp)
    if (cote) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(partGauche), verticalArrangement = espacement) { gauche() }
        Column(Modifier.weight(1f - partGauche), verticalArrangement = espacement) { droite() }
    }
    else Column(verticalArrangement = espacement) {
        if (droiteDAbord) droite()
        gauche()
        if (!droiteDAbord) droite()
    }
}

@Composable
private fun CalculEnCours() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 24.dp)) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = VetNutriColors.Primary)
        Spacer(Modifier.width(12.dp))
        Text(translate("fabrication.calculEnCours"), fontSize = 14.sp)
    }
}

/** Ce qui manque pour calculer, avec le chemin pour le compléter. */
@Composable
private fun ManquesAtelier(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    manques: Map<EtapeAtelier, List<String>>
) {
    val revision by viewModel.revision.collectAsState()
    Panneau {
        TitreSection(translate("fabrication.manqueTitre"))
        manques.forEach { (etape, textes) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(translate("fabrication.atelier.${etape.name}"), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    textes.forEach { LigneEtat(Icons.Default.Warning, it, VetNutriColors.Avertissement) }
                }
                // La contamination de départ est une saisie du résultat : elle se corrige ici
                if (etape == EtapeAtelier.RESULTAT) ChampContamination(viewModel, p, revision)
                else OutlinedButton(onClick = { viewModel.allerA(etape) }) { Text(translate("fabrication.completer")) }
            }
        }
    }
}

/** L'essentiel en une ligne, puis ce qu'on fait du résultat. */
@Composable
private fun Verdict(
    viewModel: FabricationAlimentViewModel,
    r: ResultatFabrication,
    perime: Boolean,
    compact: Boolean,
    onVersExploration: (AlimentEv) -> Unit
) {
    val enregistre by viewModel.alimentEnregistre.collectAsState()
    val courante by viewModel.fabricationCourante.collectAsState()
    var enregistrement by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    // Le nom et les choix donnés à l'enregistrement servent aussi à l'export
    val options = remember(courante?.uuid) { OptionsFiche(courante?.nom ?: "") }

    ChiffresCles(r)
    ActionsResultat(viewModel, r, perime, compact, { enregistrement = true }, { export = true })
    enregistre?.let { aliment ->
        Bandeau(
            translate("fabrication.message.alimentEnregistre", aliment.nom ?: ""),
            VetNutriColors.Conforme, Icons.Default.CheckCircle,
            action = translate("fabrication.versExploration") to { onVersExploration(aliment) }
        )
    }
    if (enregistrement) DialogueEnregistrerAliment(viewModel, r, options) { enregistrement = false }
    if (export) DialogueExporterAliment(viewModel, r, options) { export = false }
}

/** Seuils respectés, énergie, humidité, protéines et coût du produit fini. */
@Composable
private fun ChiffresCles(r: ResultatFabrication) {
    val respectes = r.seuils.count { it.respecte }
    val complet = respectes == r.seuils.size
    FlowRow(mainAxisSpacing = 28.dp, crossAxisSpacing = 6.dp, modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                iconeConformite(complet),
                contentDescription = null, tint = couleurConformite(complet), modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (complet) translate("fabrication.verdict.complet")
                else translate("fabrication.verdict.partiel", respectes.toString(), r.seuils.size.toString()),
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = couleurConformite(complet)
            )
        }
        Mesure(translate("fabrication.kpi.energie"), "${nombreCourt(r.energie, 0)} kcal/100 g")
        Mesure(translate("fabrication.kpi.humidite"), pourcent(nombreCourt(r.humidite, 1)))
        r.teneurs.firstOrNull { it.nutriment == NutrientMain.PROTEINE }?.let {
            Mesure(nomTraduitNutriment(NutrientMain.PROTEINE), pourcent(nombreCourt(it.valeur, 1)))
        }
        r.coutKg?.let {
            Mesure(translate("fabrication.kpi.cout"), "${nombreCourt(it, 2)} ${translate("fabrication.kpi.coutUnite")}")
        }
    }
}

/** Une valeur du produit fini : libellé discret au-dessus, valeur dessous. */
@Composable
private fun Mesure(titre: String, valeur: String) = Column {
    Text(titre, fontSize = 11.sp, color = couleurDiscrete())
    Text(valeur, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}

/** Enregistrer le produit fini, l'exporter, exporter le tableau, ou figer la formule trouvée. */
@Composable
private fun ActionsResultat(
    viewModel: FabricationAlimentViewModel,
    r: ResultatFabrication,
    perime: Boolean,
    compact: Boolean,
    onEnregistrer: () -> Unit,
    onExporter: () -> Unit
) {
    val scope = rememberCoroutineScope()
    fun exporterTableau() {
        scope.launch { saveCsvFileForExport(viewModel.csvFabrication(), "fabrication-aliment.csv") }
    }
    val exporterAliment = translate("fabrication.exporterAliment")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 6.dp)
    ) {
        BoutonPrincipal(onClick = onEnregistrer, enabled = !perime) {
            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(translate("fabrication.enregistrerAliment"))
        }
        if (!compact) OutlinedButton(onClick = onExporter, enabled = !perime) { Text(exporterAliment) }
        MenuActions(
            listOfNotNull(
                ActionMenu(exporterAliment, Icons.Default.FileDownload, onExporter, active = !perime)
                    .takeIf { compact },
                ActionMenu(translate("fabrication.exporter"), Icons.Default.TableChart, ::exporterTableau),
                ActionMenu(
                    translate("fabrication.reprendreFormule"), Icons.Default.PushPin, { viewModel.reprendreFormule() }
                ).takeIf { r.configuration.mode != ModeFormule.RECETTE_FIXE }
            )
        )
    }
}

/** Avis du calcul et seuils manqués ; rien à montrer si tout va bien. */
@Composable
private fun PointsAVerifier(r: ResultatFabrication) {
    val manques = r.seuilsManques
    if (manques.isNotEmpty()) CarteResultat(
        translate("fabrication.manques.titre", manques.size.toString()), translate("fabrication.manques.aide")
    ) {
        manques.forEach { LigneSeuil(it, r.configuration.references.size > 1) }
    }
    if (r.avis.isNotEmpty()) CarteResultat(translate("fabrication.avisTitre")) {
        r.avis.forEach { LigneEtat(it.icone, it.texte, it.couleur) }
    }
}

/** Matières premières retenues, de la plus à la moins présente, et celles que le calcul a écartées. */
@Composable
private fun OngletFormule(r: ResultatFabrication) {
    CarteResultat(
        translate("fabrication.formule.titre"),
        translate(
            "fabrication.formule.aide", nombreCourt(r.configuration.tailleLot, 1), nombreCourt(r.masseMatieres, 1)
        )
    ) {
        val maximum = r.recette.maxOf { it.part }.coerceAtLeast(1e-9)
        val (utilisees, ecartees) = r.recette.sortedByDescending { it.part }.partition { it.part > 0.0 }
        utilisees.forEach { LigneFormule(it, maximum, nomEtape(r.configuration.procede.etapes[it.matiere.etape])) }
        if (ecartees.isNotEmpty()) Text(
            translate("fabrication.nonUtilisees", ecartees.joinToString { it.matiere.nom }),
            fontSize = 12.sp, color = couleurDiscrete()
        )
    }
}

/** Masse, part et coût d'une matière première, et l'[etape] où elle entre ; [maximum] : la plus grande des parts. */
@Composable
private fun LigneFormule(l: LigneRecette, maximum: Double, etape: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(l.matiere.nom, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${nombreCourt(l.masse, 2)} kg", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                pourcent(nombreCourt(l.part, 2)),
                fontSize = 14.sp, textAlign = TextAlign.End, modifier = Modifier.width(76.dp)
            )
        }
        BarreGrandeur((l.part / maximum).toFloat())
        Text(
            listOfNotNull(
                translate("fabrication.entreA", "${l.matiere.etape + 1}. $etape"),
                l.cout?.let { translate("fabrication.coutLigne", nombreCourt(it, 2)) }
            ).joinToString(", "),
            fontSize = 12.sp, color = couleurDiscrete()
        )
    }
}

/** Nom et contenu de la fiche à créer pour le produit fini. */
@Composable
private fun DialogueEnregistrerAliment(
    viewModel: FabricationAlimentViewModel,
    r: ResultatFabrication,
    options: OptionsFiche,
    onDismiss: () -> Unit
) {
    DialogueAdaptatif(
        titre = translate("fabrication.enregistrerAlimentTitre"),
        onDismiss = onDismiss,
        boutons = {
            BoutonsDialogue(translate("general.save"), options.nom.isNotBlank(), onDismiss) {
                viewModel.enregistrerAliment(options.nom, options.avecPartielles, options.citer)
                onDismiss()
            }
        }
    ) {
        ChampNomAliment(options)
        Text(translate("fabrication.enregistrerAlimentAide"), fontSize = 12.sp)
        ChampsFiche(options, r)
    }
}

private val ConformiteProfil.conforme: Boolean
    get() = manques.isEmpty() && nonRenseignes.isEmpty()

/** Respect des besoins selon le poids et K, référentiel par référentiel, puis seuil par seuil. */
@Composable
private fun OngletConformite(r: ResultatFabrication) {
    var choisie by remember(r) { mutableStateOf<ConformiteProfil?>(null) }
    r.configuration.references.forEach { ref ->
        val lignes = r.conformites.filter { it.reference.uuid == ref.uuid }
        val conformes = lignes.count { it.conforme }
        CarteResultat(
            ref.nom, translate("fabrication.conformite.aide", conformes.toString(), lignes.size.toString())
        ) {
            GrilleConformite(lignes, choisie) { choisie = if (choisie == it) null else it }
            choisie?.takeIf { it.reference.uuid == ref.uuid }?.let { DetailProfil(it) }
        }
    }
    CarteResultat(translate("fabrication.conformite.seuils"), translate("fabrication.conformite.seuilsAide")) {
        r.seuils.sortedWith(compareBy({ it.respecte }, { nomTraduitNutriment(it.seuil.nutriment) }))
            .forEach { LigneSeuil(it, r.configuration.references.size > 1) }
    }
}

private val largeurAxe = 64.dp
private val largeurCase = 52.dp

/** Une case par poids (colonnes) et par K (lignes) ; toucher une case en montre le détail. */
@Composable
private fun GrilleConformite(
    lignes: List<ConformiteProfil>,
    choisie: ConformiteProfil?,
    onChoix: (ConformiteProfil) -> Unit
) {
    val poids = lignes.map { it.poids }.distinct().sorted()
    val ks = lignes.map { it.k }.distinct().sorted()
    val parCase = lignes.associateBy { it.poids to it.k }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                translate("fabrication.conformite.axes"),
                fontSize = 11.sp, color = couleurDiscrete(), modifier = Modifier.width(largeurAxe)
            )
            poids.forEach {
                Text(
                    nombreCourt(it, 2),
                    fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.width(largeurCase)
                )
            }
        }
        ks.forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(nombreCourt(k, 2), fontSize = 11.sp, modifier = Modifier.width(largeurAxe))
                poids.forEach { w ->
                    val c = parCase[w to k]
                    CaseConformite(c, choisie = c != null && c == choisie, onChoix)
                }
            }
        }
    }
    Aide(translate("fabrication.conformite.legende"))
}

/** Nombre de besoins manqués ou inconnus d'un animal ; [c] null : combinaison non évaluée. */
@Composable
private fun CaseConformite(c: ConformiteProfil?, choisie: Boolean, onChoix: (ConformiteProfil) -> Unit) {
    val forme = RoundedCornerShape(3.dp)
    val couleur = when {
        c == null -> GrisNonEvaluable
        c.manques.isNotEmpty() -> VetNutriColors.HorsLimites
        c.nonRenseignes.isNotEmpty() -> VetNutriColors.Avertissement
        else -> VetNutriColors.Conforme
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.width(largeurCase).height(40.dp).padding(1.dp)
            .background(couleur, forme)
            .border(if (choisie) 2.dp else 0.dp, if (choisie) Color.Black else Color.Transparent, forme)
            .clickable(enabled = c != null) { c?.let(onChoix) }
    ) {
        // Le nombre (ou la coche) porte l'information, pas la couleur seule
        val total = c?.let { it.manques.size + it.nonRenseignes.size } ?: 0
        Text(
            if (total == 0) "✓" else total.toString(),
            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
}

/** Besoins manqués et besoins non évaluables de l'animal choisi dans la grille. */
@Composable
private fun DetailProfil(c: ConformiteProfil) {
    Column(
        Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.05f), RoundedCornerShape(6.dp))
            .padding(10.dp)
    ) {
        Text(
            translate(
                "fabrication.conformite.profil",
                nombreCourt(c.poids, 2), nombreCourt(c.k, 2), nombreCourt(c.quantite, 0)
            ),
            fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
        if (c.conforme)
            LigneEtat(
                Icons.Default.CheckCircle, translate("fabrication.conformite.toutRespecte"), VetNutriColors.Conforme
            )
        c.manques.forEach { LigneEtat(Icons.Default.Warning, it, VetNutriColors.HorsLimites) }
        c.nonRenseignes.forEach {
            LigneEtat(
                Icons.Default.Warning, translate("fabrication.conformite.nonRenseigne", it),
                VetNutriColors.Avertissement
            )
        }
    }
}

/** Un seuil : valeur atteinte face à la limite ; [avecReference] ajoute le référentiel d'où il vient. */
@Composable
private fun LigneSeuil(e: SeuilEvalue, avecReference: Boolean) {
    val s = e.seuil
    val unite = when {
        s.ratio -> ""
        s.parMatiereSeche -> " " + s.nutriment.ue.symbole + translate("affichageUnite.kgMatiereSeche")
        else -> " " + s.nutriment.ue.symbole + "/1000 kcal"
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        IconeConformite(e.respecte)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${nomTraduitNutriment(s.nutriment)} · ${translate("multiration.niveau.${s.niveau.name}")}",
                fontSize = 13.sp
            )
            Text(
                listOfNotNull(
                    translate(
                        if (s.minimum) "fabrication.auMoins" else "fabrication.auPlus",
                        nombreSignificatif(s.valeur) + unite
                    ),
                    if (avecReference) s.reference.nom else null,
                    if (e.partiel) translate("fabrication.partielle") else null
                ).joinToString(" · "),
                fontSize = 11.sp, color = couleurDiscrete(), maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(nombreSignificatif(e.valeur), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (e.pourcentage.isFinite())
                Text(pourcent(nombreCourt(e.pourcentage, 0)), fontSize = 11.sp, color = couleurDiscrete())
        }
    }
}
