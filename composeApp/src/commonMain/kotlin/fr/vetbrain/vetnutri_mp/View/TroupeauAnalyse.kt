package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Data.AnalyseTroupeau
import fr.vetbrain.vetnutri_mp.Data.AnalyseTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.ConformiteResult
import fr.vetbrain.vetnutri_mp.Data.ConformiteStatus
import fr.vetbrain.vetnutri_mp.Data.LigneApportTroupeau
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.parametresType
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

// Ration du troupeau : répartition entre les groupes et apports au troupeau entier

private val couleurEcartTroupeau = Color(0xFFE08A00)
private val couleurLigneAlternee = Color(0xFFF4F9F9)
private val formeCarte = RoundedCornerShape(10.dp)

/** Nombre de groupes montrés d'abord sur un écran étroit. */
private const val GROUPES_VISIBLES = 3

private val NIVEAUX = listOf(Reflevel.MIN, Reflevel.OPTIMIN, Reflevel.OPTIMAX, Reflevel.MAX)

private fun kcal(energie: Double?): String = energie?.let { "${formaterNombreTroupeau(it, 0)} kcal" } ?: "—"

/**
 * Panneau « Troupeau » de l'onglet Rations : choix de ce qui est analysé (le troupeau entier, ou un
 * individu d'un groupe) et répartition de la ration du troupeau au prorata des besoins
 * énergétiques. L'état du troupeau (effectifs, poids, référentiels, K, variables) se définit dans
 * la consultation, pas ici.
 */
@Composable
fun PanneauTroupeauConsultation(
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val animal by viewModel.animal.collectAsState()
    val consultation by viewModel.selectedConsultation.collectAsState()
    val typeAnalyse by viewModel.typeTroupeauAnalyse.collectAsState()
    val analyseTroupeau by viewModel.analyseTroupeau.collectAsState()
    val portee by viewModel.rationAnalysisScope.collectAsState()
    val types = animal?.typesTroupeau.orEmpty()
    val c = consultation ?: return
    val analyse = analyseTroupeau

    Card(modifier = modifier, elevation = 2.dp, shape = formeCarte) {
        BoxWithConstraints {
            val etroit = maxWidth < AppSizes.breakpointCompact
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // L'ajustement de la ration passe sur sa propre ligne en écran étroit
                val ajustement: @Composable () -> Unit = {
                    if (analyse != null && typeAnalyse == null && !portee.estGroupe) AjustementDeRation(analyse) {
                        val fait = viewModel.ajusterRationTroupeauEnergie()
                        showSnackbar(translate(if (fait) "troupeau.quantitesAjustees" else "troupeau.analyseEnCours"))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = translate("troupeau.troupeauEffectif", texteNbAnimaux(types.effectif(c))),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = VetNutriColors.Primary,
                        modifier = Modifier.weight(1f)
                    )
                    if (!etroit) ajustement()
                }
                if (etroit) ajustement()

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = translate("troupeau.analyser"),
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = Color.DarkGray
                    )
                    PuceTroupeau(translate("troupeau.troupeauEntier"), typeAnalyse == null, enabled = true) {
                        viewModel.selectTypeTroupeau(null)
                    }
                    types.forEach { type ->
                        PuceTroupeau(
                            libelle = "${type.nomAffiche()} · ${c.parametresType(type).nombre}",
                            choisi = typeAnalyse == type.id,
                            enabled = analyse?.type(type.id)?.repartie == true
                        ) { viewModel.selectTypeTroupeau(type.id) }
                    }
                }
                if (types.isEmpty()) AlerteTroupeau(translate("troupeau.aucunGroupe"))
                // Retoucher le groupe analysé revient au troupeau entier
                if (analyse != null) SyntheseTroupeau(analyse, typeAnalyse, etroit) { id ->
                    viewModel.selectTypeTroupeau(id.takeIf { it != typeAnalyse })
                }
            }
        }
    }
}

/** Facteur qui couvrirait exactement le besoin du troupeau, et de quoi l'appliquer à la ration. */
@Composable
private fun AjustementDeRation(analyse: AnalyseTroupeau, onAjuster: () -> Unit) {
    val facteur = analyse.facteurAjustementEnergie
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (facteur != null) Text("× ${formaterNombreTroupeau(facteur, 3)}", fontSize = 12.sp, color = Color.Gray)
        OutlinedButton(
            onClick = onAjuster,
            enabled = facteur != null && analyse.quantiteTotale > 0.0,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) { Text(translate("troupeau.ajusterRation"), fontSize = 12.sp) }
    }
}

/** Puce de choix de ce qui est analysé (troupeau entier ou groupe). */
@Composable
private fun PuceTroupeau(libelle: String, choisi: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val forme = RoundedCornerShape(16.dp)
    Surface(
        shape = forme,
        color = if (choisi) VetNutriColors.Primary else Color.Transparent,
        border = BorderStroke(1.dp, if (choisi) VetNutriColors.Primary else couleurBordureTroupeau),
        modifier = Modifier.clip(forme).clickable(enabled = enabled && !choisi, onClick = onClick)
    ) {
        Text(
            text = libelle,
            fontSize = 12.sp,
            fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal,
            color = when {
                choisi -> VetNutriColors.OnPrimary
                enabled -> VetNutriColors.PrimaryVariant
                else -> Color.Gray
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/** Une part de la ration revient à ce groupe : la ration d'un de ses individus peut être analysée. */
private val AnalyseTypeTroupeau.repartie: Boolean get() = (facteur ?: 0.0) > 0.0

private val AnalyseTypeTroupeau.titre: String get() = "${type.nomAffiche()} · ${parametres.nombre}"

/** Part de la ration du troupeau, en %. */
private val AnalyseTypeTroupeau.partLisible: String?
    get() = part?.let { pourcent(formaterNombreTroupeau(it * 100.0, 1)) }

/** Aliments de la ration d'un individu, ou ce qui empêche de la calculer. */
private val AnalyseTypeTroupeau.alimentsParIndividu: String
    get() = rationParAnimal?.alimentMutableList?.filter { it.quantite > 0.0 }
        ?.joinToString(" · ") { "${it.aliment?.nom ?: "?"} ${formaterGrammesTroupeau(it.quantite)}" }
        ?: message ?: "—"

/** Couverture énergétique : vert entre 90 et 110 %, orange jusqu'à 80 / 120 %, rouge au-delà. */
private fun couleurCouverture(pourcentage: Double): Color = when (pourcentage) {
    in 90.0..110.0 -> VetNutriColors.Conforme
    in 80.0..120.0 -> couleurEcartTroupeau
    else -> VetNutriColors.HorsLimites
}

/** Couverture du besoin énergétique d'un individu ; rien si elle n'est pas connue. */
@Composable
private fun PastilleCouverture(groupe: AnalyseTypeTroupeau, inconnue: @Composable () -> Unit = {}) {
    val couverture = groupe.couvertureEnergie ?: return inconnue()
    PastilleTroupeau(pourcent(formaterNombreTroupeau(couverture, 0)), couleurCouverture(couverture))
}

/** Nombre de nutriments hors normes dans la ration d'un individu ; rien sans ration. */
@Composable
private fun PastilleHorsNormes(groupe: AnalyseTypeTroupeau, sansRation: @Composable () -> Unit = {}) {
    if (groupe.rationParAnimal == null) return sansRation()
    val nombre = groupe.nonConformes.size
    if (nombre == 0) PastilleTroupeau(translate("commun.aucun"), VetNutriColors.Conforme)
    else PastilleTroupeau(translate("troupeau.nbHorsNormes", nombre.toString()), VetNutriColors.HorsLimites)
}

/** Ration, besoin et couverture du troupeau, ce qui empêche la répartition, puis chaque groupe. */
@Composable
private fun SyntheseTroupeau(
    analyse: AnalyseTroupeau,
    typeAnalyse: String?,
    etroit: Boolean,
    onAnalyser: (String) -> Unit
) {
    val besoin = analyse.besoinGroupe
    val energie = analyse.energieGroupe
    val couverture = if (besoin != null && energie != null && besoin > 0.0) energie / besoin * 100.0 else null
    val ration = formaterGrammesTroupeau(analyse.quantiteTotale) + translate("troupeau.parJour")
    val tuiles: List<@Composable (Modifier) -> Unit> = listOf(
        { TuileTroupeau(translate("troupeau.rationTroupeau"), ration, it) },
        { TuileTroupeau(translate("troupeau.besoinTroupeau"), kcal(besoin), it) },
        { TuileTroupeau(translate("troupeau.energieApportee"), kcal(energie), it) },
        {
            TuileTroupeau(
                libelle = translate("troupeau.couverture"),
                valeur = couverture?.let { pourcent(formaterNombreTroupeau(it, 0)) } ?: "—",
                modifier = it,
                couverture = couverture
            )
        }
    )
    // Une rangée de quatre tuiles, ou une grille 2 × 2 en écran étroit
    tuiles.chunked(if (etroit) 2 else 4).forEach { rangee ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            rangee.forEach { tuile -> tuile(Modifier.weight(1f)) }
        }
    }
    analyse.problemes.forEach { AlerteTroupeau("• $it") }
    if (etroit) CartesDesGroupes(analyse.types, typeAnalyse, onAnalyser)
    else TableauDesGroupes(analyse.types, typeAnalyse, onAnalyser)
}

/** Chiffre du troupeau ; [couverture] (%) : le colore et l'accompagne d'une barre. */
@Composable
private fun TuileTroupeau(libelle: String, valeur: String, modifier: Modifier, couverture: Double? = null) = Column(
    modifier = modifier.cadreTroupeau().padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp)
) {
    val couleur = couverture?.let { couleurCouverture(it) } ?: VetNutriColors.OnSurface
    Text(libelle, fontSize = 11.sp, color = Color.Gray, maxLines = 1)
    Text(valeur, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = couleur, maxLines = 1)
    if (couverture != null) LinearProgressIndicator(
        progress = (couverture / 100.0).toFloat().coerceIn(0f, 1f),
        color = couleur,
        backgroundColor = couleurBordureTroupeau,
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
    )
}

/** Groupes en écran étroit : une carte chacun, les premiers d'abord. */
@Composable
private fun CartesDesGroupes(groupes: List<AnalyseTypeTroupeau>, typeAnalyse: String?, onAnalyser: (String) -> Unit) {
    var tous by remember { mutableStateOf(false) }
    (if (tous) groupes else groupes.take(GROUPES_VISIBLES)).forEach { groupe ->
        key(groupe.type.id) { CarteGroupeTroupeau(groupe, groupe.type.id == typeAnalyse, onAnalyser) }
    }
    val autres = groupes.size - GROUPES_VISIBLES
    if (autres > 0) TextButton(onClick = { tous = !tous }) {
        Text(
            text = if (tous) translate("troupeau.moinsDeGroupes")
            else translate("troupeau.autresGroupes", autres.toString()),
            fontSize = 12.sp
        )
    }
}

/** Groupe du troupeau en écran étroit : une carte cliquable au lieu d'une ligne de tableau. */
@Composable
private fun CarteGroupeTroupeau(groupe: AnalyseTypeTroupeau, choisi: Boolean, onAnalyser: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, if (choisi) VetNutriColors.Primary else couleurBordureTroupeau, formeCadreTroupeau)
            .clip(formeCadreTroupeau)
            .background(if (choisi) VetNutriColors.Primary.copy(alpha = 0.08f) else Color.White)
            .clickable(enabled = groupe.repartie || choisi) { onAnalyser(groupe.type.id) }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(groupe.titre, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            PastilleCouverture(groupe)
            PastilleHorsNormes(groupe)
        }
        Text(
            text = listOfNotNull(
                groupe.partLisible?.let { translate("troupeau.colPart") + " " + it },
                groupe.besoinEnergetique?.let { translate("troupeau.colBesoinIndividu") + " " + kcal(it) }
            ).joinToString(" · "),
            fontSize = 12.sp,
            color = Color.DarkGray
        )
        Text(groupe.alimentsParIndividu, fontSize = 12.sp)
    }
}

/** Colonnes du tableau des groupes : titre et part de la largeur. */
private enum class ColonneGroupe(val cle: String, val largeur: Float) {
    GROUPE("troupeau.colGroupe", 1.3f),
    PART("troupeau.colPart", 0.6f),
    BESOIN("troupeau.colBesoinIndividu", 0.9f),
    ENERGIE("troupeau.colEnergieIndividu", 0.9f),
    COUVERTURE("troupeau.couverture", 0.7f),
    HORS_NORMES("troupeau.colHorsNormes", 0.8f),
    RATION("troupeau.colRationIndividu", 2.2f)
}

/** Une ligne cliquable par groupe : elle montre l'analyse d'un de ses individus. */
@Composable
private fun TableauDesGroupes(groupes: List<AnalyseTypeTroupeau>, typeAnalyse: String?, onAnalyser: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().border(1.dp, couleurBordureTroupeau, formeCadreTroupeau).clip(formeCadreTroupeau)) {
        Row(Modifier.fillMaxWidth().background(couleurEnteteTroupeau).padding(horizontal = 10.dp, vertical = 6.dp)) {
            ColonneGroupe.entries.forEach { colonne ->
                Text(
                    text = translate(colonne.cle),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.PrimaryVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(colonne.largeur)
                )
            }
        }
        Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
            groupes.forEachIndexed { i, groupe ->
                key(groupe.type.id) {
                    if (i > 0) Divider(color = couleurBordureTroupeau)
                    LigneDeGroupe(groupe, groupe.type.id == typeAnalyse, onAnalyser)
                }
            }
        }
    }
}

@Composable
private fun LigneDeGroupe(groupe: AnalyseTypeTroupeau, choisi: Boolean, onAnalyser: (String) -> Unit) = Row(
    modifier = Modifier.fillMaxWidth()
        .background(if (choisi) VetNutriColors.Primary.copy(alpha = 0.10f) else Color.Transparent)
        .clickable(enabled = groupe.repartie || choisi) { onAnalyser(groupe.type.id) }
        .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    @Composable
    fun texte(texte: String, colonne: ColonneGroupe, lignes: Int = Int.MAX_VALUE) =
        Text(texte, Modifier.weight(colonne.largeur), fontSize = 12.sp, maxLines = lignes)

    val inconnu = @Composable { Text("—", fontSize = 12.sp) }

    Row(Modifier.weight(ColonneGroupe.GROUPE.largeur), verticalAlignment = Alignment.CenterVertically) {
        if (choisi) Box(Modifier.size(width = 3.dp, height = 16.dp).background(VetNutriColors.Primary))
        Text(
            text = groupe.titre,
            fontSize = 12.sp,
            fontWeight = if (choisi) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(start = if (choisi) 6.dp else 0.dp)
        )
    }
    texte(groupe.partLisible ?: "—", ColonneGroupe.PART)
    texte(kcal(groupe.besoinEnergetique), ColonneGroupe.BESOIN)
    texte(kcal(groupe.energieParAnimal), ColonneGroupe.ENERGIE)
    Box(Modifier.weight(ColonneGroupe.COUVERTURE.largeur)) { PastilleCouverture(groupe, inconnu) }
    Box(Modifier.weight(ColonneGroupe.HORS_NORMES.largeur)) { PastilleHorsNormes(groupe, inconnu) }
    texte(groupe.alimentsParIndividu, ColonneGroupe.RATION, lignes = 2)
}

private val LigneApportTroupeau.horsNormes: Boolean
    get() = statutTroupeau != null || groupesHorsNormes.isNotEmpty()

/**
 * Analyse des apports au troupeau entier : apport total de la ration du troupeau et somme des
 * besoins de tous les individus, nutriment par nutriment, avec les groupes hors normes.
 * [defilementVertical] : seulement si la hauteur est bornée ; dans une colonne déjà défilante, un
 * second défilement vertical n'est pas mesurable.
 */
@Composable
fun AnalyseApportsTroupeau(
    analyse: AnalyseTroupeau?,
    /** Apports au troupeau entier, calculés par le ViewModel (apportsTroupeauEntier). */
    lignes: List<LigneApportTroupeau>,
    modifier: Modifier = Modifier,
    defilementVertical: Boolean = false
) {
    var seulementHorsNormes by remember { mutableStateOf(false) }
    val disponible = analyse != null && lignes.isNotEmpty()
    // Ordre stable : énergie, puis nutriments hors normes, puis ordre alphabétique
    val affichees = remember(lignes, seulementHorsNormes) {
        lignes.filter { !seulementHorsNormes || it.horsNormes }.sortedWith(
            compareBy<LigneApportTroupeau>(
                { it.nutriment != NutrientMain.ENERGIE },
                { !it.horsNormes },
                { nomTraduitNutriment(it.nutriment) }
            )
        )
    }
    Card(modifier = modifier, elevation = 2.dp, shape = formeCarte) {
        Column(
            modifier = Modifier.padding(14.dp)
                .then(if (defilementVertical) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val titre = @Composable {
                    Text(
                        text = translate("troupeau.apportsTroupeauEntier"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = VetNutriColors.Primary
                    )
                }
                val filtre = @Composable {
                    if (disponible) LigneACocher(
                        coche = seulementHorsNormes,
                        onCoche = { seulementHorsNormes = it },
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                    ) {
                        Text(
                            text = translate("troupeau.seulementHorsNormes"),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                }
                // Le filtre passe sous le titre en écran étroit
                if (maxWidth < 460.dp) Column {
                    titre()
                    filtre()
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    titre()
                    Spacer(Modifier.weight(1f))
                    filtre()
                }
            }
            if (disponible) TableauDesApports(affichees)
            else {
                Text(translate("troupeau.analyseIndisponible"), fontSize = 12.sp, color = Color.Gray)
                analyse?.problemes?.forEach { AlerteTroupeau("• $it") }
            }
        }
    }
}

private val LARGEUR_NUTRIMENT = 170.dp
private val LARGEUR_APPORT = 110.dp
private val LARGEUR_SEUIL = 72.dp
private val LARGEUR_STATUT = 140.dp
private val LARGEUR_GROUPES = 340.dp
private val ECART_STATUT = 12.dp

/** Tableau plus large que l'écran, qui défile de gauche à droite. */
@Composable
private fun TableauDesApports(lignes: List<LigneApportTroupeau>) =
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row(
            modifier = Modifier.background(couleurEnteteTroupeau, RoundedCornerShape(6.dp)).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CelluleEntete(translate("troupeau.colNutriment"), LARGEUR_NUTRIMENT)
            CelluleEntete(translate("troupeau.colApport"), LARGEUR_APPORT, aDroite = true)
            NIVEAUX.forEach { CelluleEntete(it.name, LARGEUR_SEUIL, aDroite = true) }
            Spacer(Modifier.width(ECART_STATUT))
            CelluleEntete(translate("troupeau.colTroupeau"), LARGEUR_STATUT)
            CelluleEntete(translate("troupeau.colGroupesHorsNormes"), LARGEUR_GROUPES)
        }
        lignes.forEachIndexed { i, ligne ->
            Row(
                modifier = Modifier.background(if (i % 2 == 1) couleurLigneAlternee else Color.Transparent)
                    .heightIn(min = 28.dp).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) { CellulesDApport(ligne) }
        }
        Text(
            text = translate("troupeau.valeurIncomplete"),
            fontSize = 10.sp,
            color = Color.Gray,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

/** Titre d'une colonne : les nombres sont alignés à droite. */
@Composable
private fun CelluleEntete(texte: String, largeur: Dp, aDroite: Boolean = false) = Text(
    text = texte,
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    color = VetNutriColors.PrimaryVariant,
    textAlign = if (aDroite) TextAlign.End else TextAlign.Start,
    maxLines = 1,
    modifier = Modifier.width(largeur).padding(start = if (aDroite) 0.dp else 8.dp)
)

/** Nutriment, apport, seuils, statut pour le troupeau et groupes hors normes. */
@Composable
private fun RowScope.CellulesDApport(ligne: LigneApportTroupeau) {
    @Composable
    fun nombre(texte: String, largeur: Dp, couleur: Color = Color.Unspecified) =
        Text(texte, Modifier.width(largeur), fontSize = 12.sp, color = couleur, textAlign = TextAlign.End)

    Text(
        text = nomTraduitNutriment(ligne.nutriment),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier.width(LARGEUR_NUTRIMENT).padding(start = 8.dp)
    )
    val unite = if (ligne.nutriment == NutrientMain.ENERGIE) "kcal" else ligne.unite.symbole
    nombre("${formaterNombreTroupeau(ligne.apport)} $unite" + if (ligne.complet) "" else " *", LARGEUR_APPORT)
    NIVEAUX.forEach { niveau ->
        nombre(ligne.seuils[niveau]?.let { formaterNombreTroupeau(it) }.orEmpty(), LARGEUR_SEUIL, Color.Gray)
    }
    Spacer(Modifier.width(ECART_STATUT))
    Box(Modifier.width(LARGEUR_STATUT)) { StatutDuTroupeau(ligne) }
    // Deux groupes nommés au plus, puis « +N » : une ligne de tableau par nutriment
    val groupes = ligne.groupesHorsNormes.map { (nom, ecart) -> "$nom (${ecart.enClair()})" }
    Text(
        text = if (groupes.isEmpty()) "—"
        else groupes.take(2).joinToString(" · ") + if (groupes.size > 2) "  +${groupes.size - 2}" else "",
        fontSize = 12.sp,
        color = if (groupes.isEmpty()) Color.Gray else VetNutriColors.HorsLimites,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(LARGEUR_GROUPES)
    )
}

/** « carence » ou « excès », et « optimum » quand seul celui-ci est manqué. */
private fun ConformiteResult.enClair(): String {
    val carence = status == ConformiteStatus.CARENCE || status == ConformiteStatus.CARENCE_MALADIE
    val sens = translate(if (carence) "troupeau.carenceMin" else "troupeau.excesMin")
    return if (isCritical) sens else "$sens, optimum"
}

/** Apport au troupeau face à la somme des besoins ; un ratio ne se juge que groupe par groupe. */
@Composable
private fun StatutDuTroupeau(ligne: LigneApportTroupeau) {
    val statut = ligne.statutTroupeau
    when {
        ligne.ratio -> Text(translate("troupeau.ratioVoirGroupes"), fontSize = 11.sp, color = Color.Gray)
        statut == null -> PastilleTroupeau(translate("troupeau.conforme"), VetNutriColors.Conforme)
        else -> {
            val cle = when {
                statut == ConformiteStatus.CARENCE ->
                    if (ligne.critique) "troupeau.carence" else "troupeau.sousOptimum"
                ligne.critique -> "troupeau.exces"
                else -> "troupeau.dessusOptimum"
            }
            val couleur = if (ligne.critique) VetNutriColors.HorsLimites else couleurEcartTroupeau
            PastilleTroupeau(translate(cle), couleur)
        }
    }
}
