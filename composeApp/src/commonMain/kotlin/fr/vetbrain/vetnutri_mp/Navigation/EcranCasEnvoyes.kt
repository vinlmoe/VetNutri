package fr.vetbrain.vetnutri_mp.Navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.AlertDialog
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Cas.DeplacementFiche
import fr.vetbrain.vetnutri_mp.Cas.contenuADeplacer
import fr.vetbrain.vetnutri_mp.Cas.duplicatasDesCas
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Data.ficheDeTdCopiee
import fr.vetbrain.vetnutri_mp.Data.fichesDeLectureRestees
import fr.vetbrain.vetnutri_mp.LocalActionsCompteEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.View.ActionsMesTd
import fr.vetbrain.vetnutri_mp.View.CasView
import fr.vetbrain.vetnutri_mp.View.CopieDeTd
import fr.vetbrain.vetnutri_mp.View.LocalDeplacerDuplicata
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas
import kotlinx.coroutines.launch

/**
 * Cas envoyés et reçus. Un cas s'ouvre dans la fiche animal habituelle : l'auteur et un co-auteur (collègue du même
 * espace) retrouvent la fiche d'origine, modifiable, avec les commentaires ; un destinataire lit une fiche importée le
 * temps de la lecture, ou en garde un duplicata.
 */
@Composable
internal fun EcranCasEnvoyes(nav: AppNavController, models: AppNavModels) {
    val casViewModel = models.casViewModel
    val notation = models.examGradingViewModel
    val fiche = models.animalDetailViewModel
    val ecran by casViewModel.ecran.collectAsState()
    val animaux by models.animalListViewModel.animals.collectAsState()
    val actionsWeb = LocalActionsCompteEnLigne.current
    val etatSync = LocalSynchronisation.current?.etat?.collectAsState()?.value
    val espaceCourant = etatSync?.espace
    val espaces = etatSync?.espacesDisponibles.orEmpty()
    // Compte et espace qui lisent : les fiches importées d'un cas ont des identifiants propres à chacun
    val lecteur = etatSync?.compte?.id?.let { "$it/${espaceCourant?.id.orEmpty()}" }

    LaunchedEffect(Unit) {
        // Fiche de lecture restée d'un cas quitté autrement que par « Retour » (Paramètres…)
        notation.retirerFichesDeLecture()
        casViewModel.chargerReglage()
    }
    // Fiches de lecture restées dans la base (page fermée pendant la lecture) : la liste des animaux les montrerait
    // comme « Animal anonyme »
    val restees = remember(animaux, ecran.recus, ecran.envoyes, lecteur) {
        fichesDeLectureRestees(
            animaux.map { it.uuid }, (ecran.recus + ecran.envoyes).mapTo(mutableSetOf()) { it.id }, lecteur
        )
    }
    LaunchedEffect(restees) {
        if (restees.isNotEmpty()) notation.retirerAnimaux(restees) { models.animalListViewModel.loadAnimals() }
    }

    // Un cas reçu s'importe dans l'espace choisi pour les cas : s'il n'est pas ouvert, y passer est proposé
    val espaceVoulu = espaces.firstOrNull { it.id == ecran.espaceDesCas }
    var demandeEspace by remember { mutableStateOf<Pair<CasEnvoye, () -> Unit>?>(null) }
    fun dansLEspaceDesCas(cas: CasEnvoye, action: () -> Unit) {
        if (espaceVoulu != null && espaceCourant != null && espaceVoulu.id != espaceCourant.id) {
            casViewModel.finOuverture()
            demandeEspace = cas to action
        } else action()
    }
    demandeEspace?.let { (cas, action) ->
        val passer = actionsWeb?.onOuvrirCasDansEspace
        DialogueEspaceDuCas(
            voulu = espaceVoulu?.name.orEmpty(),
            courant = espaceCourant?.name.orEmpty(),
            onPasser = if (passer == null || espaceVoulu == null) null else ({ passer(espaceVoulu.id, cas.id, null) }),
            onIci = action,
            onFermer = { demandeEspace = null }
        )
    }

    fun montrerFiche(animalId: String) {
        casViewModel.rattacher(animalId)
        nav.detailReturnScreen = Screen.CasEnvoyes
        nav.navigate(Screen.Detail)
    }

    fun ouvrirFicheDeLecture(cas: CasEnvoye) = dansLEspaceDesCas(cas) {
        val contenu = cas.content
        if (contenu == null) casViewModel.signaler(translate("cas.illisible"))
        else notation.importerCasRecu(cas.id, contenu, lecture = true, lecteur = lecteur) { animalId, erreur ->
            if (animalId == null || erreur != null) casViewModel.signaler(erreur ?: translate("cas.illisible"))
            else fiche.openAnimalReadOnly(animalId, null) { montrerFiche(animalId) }
        }
    }

    fun ouvrirCas(cas: CasEnvoye) {
        val origine = cas.animalId?.takeIf { cas.mine || cas.coauthor }
        if (origine == null) ouvrirFicheDeLecture(cas)
        // Fiche d'origine absente de cette base : fiche de lecture
        else fiche.openAnimalIfPresent(origine, onAbsent = { ouvrirFicheDeLecture(cas) }) { montrerFiche(origine) }
    }

    fun ouvrirDuplicata(animalId: String) =
        fiche.openAnimalIfPresent(animalId, onAbsent = casViewModel::finOuverture) {
            casViewModel.finOuverture()
            nav.detailReturnScreen = Screen.CasEnvoyes
            nav.navigate(Screen.Detail)
        }

    // Le duplicata est une fiche ordinaire du compte, visible dans la liste des animaux, qui porte le titre du cas
    // (un animal anonymisé n'a pas de nom)
    fun dupliquer(cas: CasEnvoye) = dansLEspaceDesCas(cas) {
        val contenu = cas.content
        if (contenu == null) casViewModel.duplique(translate("cas.illisible"))
        else notation.importerCasRecu(cas.id, contenu, titre = cas.title, lecteur = lecteur) { animalId, erreur ->
            if (erreur == null) models.animalListViewModel.loadAnimals()
            casViewModel.duplique(erreur)
            if (erreur == null && animalId != null) ouvrirDuplicata(animalId)
        }
    }

    // Déplacement d'un duplicata vers un autre espace du compte (version web seulement : une application est liée à un
    // seul espace) : copié à l'arrivée, puis retiré du départ
    val passer = actionsWeb?.onOuvrirCasDansEspace
    val arrivees = espaces.filter { it.role != "lecture" && it.id != espaceCourant?.id }
    var aDeplacer by remember { mutableStateOf<Pair<CasEnvoye, String>?>(null) }
    val deplacable = passer != null && espaceCourant != null && arrivees.isNotEmpty()
    aDeplacer?.let { (cas, animalId) ->
        if (passer != null && espaceCourant != null) DeplacementDuplicata(
            models, cas, animalId,
            nomFiche = animaux.firstOrNull { it.uuid == animalId }?.nom ?: cas.title,
            depart = espaceCourant,
            arrivees = arrivees,
            onFermer = { aDeplacer = null },
            onPasser = { deplacement -> passer(deplacement.versEspace, cas.id, deplacement) }
        )
    }
    ArriveePourUnCas(models, ecran, lecteur, onOuvrir = ::ouvrirCas)

    // Fiche d'un TD : même import qu'un duplicata de cas. Elle retrouve le corrigé par l'identifiant de la fiche
    val td = models.mesTdViewModel
    val mesTd = ActionsMesTd(
        td,
        copies = remember(animaux) {
            animaux.mapNotNull { a -> ficheDeTdCopiee(a.uuid)?.let { CopieDeTd(it, a.uuid, a.nom) } }
        },
        espace = espaceCourant?.name,
        onCopier = { lue ->
            notation.importerCasRecu(lue.id, lue.content, titre = lue.title, lecteur = lecteur) { animalId, erreur ->
                td.copieFinie(erreur)
                if (erreur == null) {
                    models.animalListViewModel.loadAnimals()
                    animalId?.let(::ouvrirDuplicata)
                }
            }
        },
        onOuvrir = ::ouvrirDuplicata
    )

    val deplacer = { cas: CasEnvoye, animalId: String -> aDeplacer = cas to animalId }.takeIf { deplacable }
    val duplicatas = remember(animaux) { duplicatasDesCas(animaux.map { it.uuid }) }
    CompositionLocalProvider(LocalDeplacerDuplicata provides deplacer) {
        CasView(
            viewModel = casViewModel,
            duplicatas = duplicatas,
            onOuvrirDuplicata = ::ouvrirDuplicata,
            accesPublicsViewModel = models.accesPublicsViewModel,
            mesTd = mesTd,
            onNavigateBack = { nav.navigate(Screen.List) },
            onSettings = nav::ouvrirParametres,
            onOuvrir = ::ouvrirCas,
            onDupliquer = ::dupliquer
        )
    }
}

/**
 * L'espace [courant] n'est pas celui des cas ([voulu]) : y passer ([onPasser]), ou importer la fiche ici. Une
 * application, liée à un seul espace, ne peut pas y passer : [onPasser] est null.
 */
@Composable
private fun DialogueEspaceDuCas(
    voulu: String,
    courant: String,
    onPasser: (() -> Unit)?,
    onIci: () -> Unit,
    onFermer: () -> Unit
) {
    @Composable
    fun Bouton(texte: String, action: () -> Unit) = TextButton(
        onClick = {
            onFermer()
            action()
        }
    ) { Text(texte) }

    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate("cas.espace.titre")) },
        text = {
            Column {
                Text(translate("cas.espace.demande", voulu, courant))
                if (onPasser == null) Text(translate("cas.espace.application", voulu))
            }
        },
        confirmButton = {
            if (onPasser != null) Bouton(translate("cas.espace.passer", voulu), onPasser)
            else Bouton(translate("cas.espace.ici"), onIci)
        },
        dismissButton = {
            if (onPasser != null) Bouton(translate("cas.espace.ici"), onIci)
            else Bouton(translate("general.cancel")) {}
        }
    )
}

/** Ouvre, dès qu'il est dans la liste, le cas pour lequel on arrive d'un autre espace, ou importe son duplicata. */
@Composable
private fun ArriveePourUnCas(
    models: AppNavModels,
    ecran: EcranCas,
    lecteur: String?,
    onOuvrir: (CasEnvoye) -> Unit
) {
    val casViewModel = models.casViewModel
    val actionsWeb = LocalActionsCompteEnLigne.current
    val portee = rememberCoroutineScope()
    LaunchedEffect(ecran.aOuvrir, ecran.recus) {
        val arrivee = ecran.aOuvrir ?: return@LaunchedEffect
        val cas = ecran.recus.firstOrNull { it.id == arrivee.casId } ?: return@LaunchedEffect
        casViewModel.demanderOuverture(null)
        val deplacement = arrivee.deplacement
        if (deplacement == null) casViewModel.ouvrir(cas, onOuvrir)
        else models.examGradingViewModel.importerCasRecu(
            cas.id, deplacement.contenu, lecteur = lecteur, deplacement = true
        ) { animalId, erreur ->
            if (animalId == null || erreur != null) {
                // Rien n'est retiré au départ : la fiche y reste
                val raison = erreur ?: translate("cas.illisible")
                casViewModel.signaler(translate("cas.deplacer.echec", raison, deplacement.depuisNom))
            } else {
                models.animalListViewModel.loadAnimals()
                portee.launch {
                    val raison = actionsWeb?.retirerFicheDeDepart?.invoke(deplacement)
                    casViewModel.informer(
                        raison ?: translate("cas.deplacer.fait", deplacement.nom, deplacement.versNom)
                    )
                }
            }
        }
    }
}

/** Demande où déplacer le duplicata [animalId] du [cas], l'exporte, puis passe dans l'espace choisi ([onPasser]). */
@Composable
private fun DeplacementDuplicata(
    models: AppNavModels,
    cas: CasEnvoye,
    animalId: String,
    nomFiche: String,
    depart: EspaceApi,
    arrivees: List<EspaceApi>,
    onFermer: () -> Unit,
    onPasser: (DeplacementFiche) -> Unit
) {
    val ecran by models.casViewModel.ecran.collectAsState()
    var enCours by remember { mutableStateOf(false) }
    DialogueDeplacement(nomFiche, depart.name, arrivees, ecran.espaceDesCas, enCours, onFermer) { arrivee ->
        enCours = true
        models.examGradingViewModel.exporterFiche(
            animalId,
            exporter = models.settingsViewModel::exportAnimalJson
        ) { animal, export, erreur ->
            onFermer()
            val contenu = export?.let { contenuADeplacer(it, animalId) }
            if (animal == null || contenu == null) models.casViewModel.signaler(erreur ?: translate("cas.illisible"))
            else onPasser(
                DeplacementFiche(
                    casId = cas.id, contenu = contenu, nom = animal.nom,
                    depuisEspace = depart.id, depuisNom = depart.name,
                    versEspace = arrivee.id, versNom = arrivee.name,
                    animalId = animalId, version = animal.versionEnLigne
                )
            )
        }
    }
}

/** Choix de l'espace où déplacer un duplicata ; [prefere] : celui des cas reçus, proposé d'abord. */
@Composable
private fun DialogueDeplacement(
    nomFiche: String,
    depart: String,
    arrivees: List<EspaceApi>,
    prefere: String?,
    enCours: Boolean,
    onFermer: () -> Unit,
    onConfirmer: (EspaceApi) -> Unit
) {
    var choisi by remember { mutableStateOf((arrivees.firstOrNull { it.id == prefere } ?: arrivees.firstOrNull())?.id) }
    val arrivee = arrivees.firstOrNull { it.id == choisi }
    AlertDialog(
        onDismissRequest = { if (!enCours) onFermer() },
        title = { Text(translate("cas.deplacer")) },
        text = {
            Column {
                Text(translate("cas.deplacer.aide", nomFiche, depart))
                arrivees.forEach { espace ->
                    LigneRadio(
                        espace.name, espace.id == choisi, { choisi = espace.id }, Modifier.fillMaxWidth(),
                        enabled = !enCours
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { arrivee?.let(onConfirmer) }, enabled = !enCours && arrivee != null) {
                Text(translate("cas.deplacer.confirmer", arrivee?.name.orEmpty()))
            }
        },
        dismissButton = {
            TextButton(onClick = onFermer, enabled = !enCours) { Text(translate("general.cancel")) }
        }
    )
}
