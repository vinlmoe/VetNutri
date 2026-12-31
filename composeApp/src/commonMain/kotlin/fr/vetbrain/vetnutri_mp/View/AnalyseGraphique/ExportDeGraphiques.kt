package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Export.ArchiveZip
import fr.vetbrain.vetnutri_mp.Export.GraphiqueExporte
import fr.vetbrain.vetnutri_mp.Export.encoderJpeg
import fr.vetbrain.vetnutri_mp.Export.exporterZip
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.github.koalaplot.core.style.KoalaPlotTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val JOURNAL = "ExportGraphiques"

/** Attente maximale des calculs d'un graphique avant de le capturer quand même. */
private const val ATTENTE_MAX_MS = 30_000L

/** Image d'un graphique, en JPEG, et sa place dans le document. */
internal class GraphiqueCapture(val graphique: GraphiqueExporte, val jpeg: ByteArray)

/** Contenu d'une archive exportée : le document et les images qu'il cite. */
internal class DossierExporte(val texte: String, val images: List<GraphiqueCapture>)

/**
 * Export des graphiques d'un écran : leur choix ([Dialogues]), leur capture dans [couche] pendant que l'écran les
 * affiche tour à tour, puis l'enregistrement de l'archive et son résultat.
 */
@Stable
internal class ExportDeGraphiques(private val couche: GraphicsLayer, private val portee: CoroutineScope) {
    /** Dialogue de choix affiché. */
    var choixOuvert by mutableStateOf(false)

    var enCours by mutableStateOf(false)
        private set

    /** Calculs en tâche de fond que les graphiques affichés signalent ; la capture attend leur fin. */
    var calculs by mutableIntStateOf(0)

    private var message by mutableStateOf<String?>(null)

    /** Zone du graphique affiché, enregistrée à chaque dessin. */
    val zoneCapturee: Modifier = Modifier.drawWithContent {
        couche.record { this@drawWithContent.drawContent() }
        drawLayer(couche)
    }

    /**
     * Enregistre l'archive « [base].zip » du dossier que [composer] constitue en changeant l'écran ; [retablir] le
     * ramène à son graphique de départ, avant le choix du fichier.
     */
    fun enregistrer(
        base: String,
        format: FormatExport,
        retablir: () -> Unit,
        composer: suspend () -> DossierExporte
    ) {
        portee.launch {
            enCours = true
            try {
                val dossier = composer()
                retablir()
                message = archiver(base, format, dossier)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(JOURNAL, "Export des graphiques impossible", e)
                message = translate("graph.export.error", e.message.orEmpty())
            } finally {
                retablir()
                enCours = false
            }
        }
    }

    /**
     * Images des [graphiques], chacun montré par [afficher] et capturé une fois ses calculs finis. [nom] : celui du
     * fichier, sans son rang ni son extension.
     */
    suspend fun <T> capturer(
        graphiques: List<T>,
        afficher: (T) -> Unit,
        nom: (T) -> String,
        titre: (T) -> String
    ): List<GraphiqueCapture> = graphiques.mapIndexed { rang, graphique ->
        afficher(graphique)
        attendreLesCalculs()
        val image = couche.toImageBitmap()
        val jpeg = withContext(AppDispatchers.Default) { encoderJpeg(image) }
        GraphiqueCapture(GraphiqueExporte("images/${rang + 1}_${nom(graphique)}.jpg", titre(graphique)), jpeg)
    }

    /**
     * Attend que le graphique affiché ait fini ses calculs : aucun signalé pendant quelques images consécutives, le
     * temps qu'un graphique qui vient d'apparaître lance les siens.
     */
    private suspend fun attendreLesCalculs() {
        val pret = withTimeoutOrNull(ATTENTE_MAX_MS) {
            var imagesSansCalcul = 0
            while (imagesSansCalcul < 3) {
                withFrameNanos {}
                imagesSansCalcul = if (calculs == 0) imagesSansCalcul + 1 else 0
            }
        }
        if (pret == null) AppLog.w(JOURNAL, "Graphique capturé avant la fin de ses calculs (délai dépassé)")
    }

    /** Dialogues de l'export : choix parmi les [graphiques], proposés dans leur ordre d'export, attente et résultat. */
    @Composable
    fun <T> Dialogues(
        titre: String,
        info: String,
        graphiques: List<T>,
        choisisParDefaut: List<T>,
        libelle: (T) -> String,
        onExport: (FormatExport, List<T>) -> Unit
    ) {
        if (choixOuvert) DialogueDeChoix(
            titre,
            info,
            graphiques,
            choisisParDefaut.toSet(),
            libelle,
            onFermer = { choixOuvert = false },
            onExport = { format, choisis ->
                choixOuvert = false
                onExport(format, choisis)
            }
        )
        if (enCours) DialogueEnCours(titre)
        message?.let { DialogueMessage(it) { message = null } }
    }
}

@Composable
internal fun rememberExportDeGraphiques(): ExportDeGraphiques {
    val couche = rememberGraphicsLayer()
    val portee = rememberCoroutineScope()
    return remember(couche, portee) { ExportDeGraphiques(couche, portee) }
}

/** Écrit l'archive « [base].zip » ; rend le message à afficher, enregistrée ou annulée. */
private suspend fun archiver(base: String, format: FormatExport, dossier: DossierExporte): String {
    val archive = withContext(AppDispatchers.Default) {
        ArchiveZip.creer(
            listOf("$base.${format.extension}" to dossier.texte.encodeToByteArray()) +
                dossier.images.map { it.graphique.fichier to it.jpeg }
        )
    }
    // Le dialogue d'enregistrement de bureau doit être ouvert hors du fil de Compose
    val enregistre = withContext(AppDispatchers.IO) { exporterZip(archive, "$base.zip") }
    return if (enregistre) translate("graph.export.success", "$base.zip") else translate("commun.exportNonEnregistre")
}

private val LocalExportDeGraphiques = staticCompositionLocalOf<ExportDeGraphiques?> { null }

/** Signale à l'export, tant que [enCours] est vrai, qu'un calcul de graphique n'est pas terminé. */
@Composable
internal fun SignalerCalculGraphique(enCours: Boolean) {
    val export = LocalExportDeGraphiques.current ?: return
    DisposableEffect(export, enCours) {
        if (enCours) export.calculs++
        onDispose { if (enCours) export.calculs-- }
    }
}

/**
 * Zone des graphiques exportables : reçoit les calculs qu'ils signalent et, pendant l'[export], coupe les animations
 * des tracés pour que l'image capturée soit celle du graphique terminé.
 */
@Composable
internal fun ZoneGraphiquesExportables(export: ExportDeGraphiques, content: @Composable () -> Unit) = KoalaPlotTheme(
    // Thème des tracés repris tel quel, seule l'animation change pendant l'export
    sizes = KoalaPlotTheme.sizes,
    animationSpec = if (export.enCours) snap() else KoalaPlotTheme.animationSpec,
    axis = KoalaPlotTheme.axis,
    legendLocation = KoalaPlotTheme.legendLocation
) {
    CompositionLocalProvider(LocalExportDeGraphiques provides export, content = content)
}

@Composable
private fun <T> DialogueDeChoix(
    titre: String,
    info: String,
    graphiques: List<T>,
    choisisParDefaut: Set<T>,
    libelle: (T) -> String,
    onFermer: () -> Unit,
    onExport: (FormatExport, List<T>) -> Unit
) {
    var format by remember { mutableStateOf(FormatExport.MARKDOWN) }
    var choisis by remember { mutableStateOf(choisisParDefaut) }
    AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(titre) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Text(info, style = MaterialTheme.typography.caption)
                Text(translate("graph.export.format"), style = MaterialTheme.typography.subtitle2)
                Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                    FormatExport.entries.forEach { propose ->
                        LigneRadio(format == propose, onChoisir = { format = propose }) { Text(propose.libelle) }
                    }
                }
                Text(translate("graph.export.charts"), style = MaterialTheme.typography.subtitle2)
                graphiques.forEach { graphique ->
                    LigneACocher(
                        graphique in choisis,
                        onCoche = { choisis = if (it) choisis + graphique else choisis - graphique },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(libelle(graphique)) }
                }
            }
        },
        confirmButton = {
            BoutonPrincipal(translate("commun.exporter"), enabled = choisis.isNotEmpty()) {
                onExport(format, graphiques.filter { it in choisis })
            }
        },
        dismissButton = { BoutonTexte(translate("general.cancel"), onClick = onFermer) }
    )
}

/** Fenêtre bloquante pendant la capture : l'écran change de graphique. */
@Composable
private fun DialogueEnCours(titre: String) = AlertDialog(
    onDismissRequest = {},
    title = { Text(titre) },
    text = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
            Text(translate("graph.export.inProgress"))
        }
    },
    confirmButton = {}
)

/** Résultat d'un export, à fermer. */
@Composable
private fun DialogueMessage(message: String, onFermer: () -> Unit) = AlertDialog(
    onDismissRequest = onFermer,
    text = { Text(message) },
    confirmButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
)
