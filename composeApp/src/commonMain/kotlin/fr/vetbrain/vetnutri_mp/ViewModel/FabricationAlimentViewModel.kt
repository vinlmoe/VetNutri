package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AnalyseBacteries
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Calage
import fr.vetbrain.vetnutri_mp.Data.CinetiqueNutriment
import fr.vetbrain.vetnutri_mp.Data.CompositionProduit
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EtapeFabrication
import fr.vetbrain.vetnutri_mp.Data.ExplorationEnregistree
import fr.vetbrain.vetnutri_mp.Data.FabricantAliment
import fr.vetbrain.vetnutri_mp.Data.FabricationException
import fr.vetbrain.vetnutri_mp.Data.FabricationJson
import fr.vetbrain.vetnutri_mp.Data.FiabiliteCinetique
import fr.vetbrain.vetnutri_mp.Data.FormeEmballage
import fr.vetbrain.vetnutri_mp.Data.MatiereSaisie
import fr.vetbrain.vetnutri_mp.Data.MesureTemperature
import fr.vetbrain.vetnutri_mp.Data.MilieuEchange
import fr.vetbrain.vetnutri_mp.Data.ModePerte
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.Penetration
import fr.vetbrain.vetnutri_mp.Data.ProcedeFabrication
import fr.vetbrain.vetnutri_mp.Data.ProcedeType
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.TypeEtape
import fr.vetbrain.vetnutri_mp.Data.calerSurMesures
import fr.vetbrain.vetnutri_mp.Data.compositionThermique
import fr.vetbrain.vetnutri_mp.Data.configuration
import fr.vetbrain.vetnutri_mp.Data.etapeProposee
import fr.vetbrain.vetnutri_mp.Data.penetrationEmballage
import fr.vetbrain.vetnutri_mp.Data.procedeType
import fr.vetbrain.vetnutri_mp.Data.rangEtape
import fr.vetbrain.vetnutri_mp.Data.simulerProcede
import fr.vetbrain.vetnutri_mp.Data.versJson
import fr.vetbrain.vetnutri_mp.Data.versParametres
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.MultiRationExplorationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** Les quatre temps de l'atelier, dans l'ordre où ils se remplissent. */
enum class EtapeAtelier { ANIMAUX, MATIERES, PROCEDE, RESULTAT }

/** Une fabrication enregistrée, telle que l'accueil la montre sans l'ouvrir. */
data class FabricationResumee(
    val uuid: String,
    val nom: String,
    val espece: Espece?,
    val nombreMatieres: Int,
    /** Vide si le procédé enregistré ne se lit pas. */
    val temperatures: List<Double>,
    val updatedAt: Long
)

/**
 * Fabrication d'un aliment complet : matières premières, procédé, pertes à la chaleur, calcul de la
 * formule et enregistrement du produit fini parmi les aliments. L'écran s'ouvre sur un accueil
 * ([etape] null), puis suit les [EtapeAtelier]. Les calculs sont dans [FabricantAliment] et [simulerProcede].
 */
class FabricationAlimentViewModel(
    private val foodRepository: FoodRepository,
    private val referenceEvRepository: ReferenceEvRepositoryInterface,
    private val equations: EquationSource,
    private val explorationRepository: MultiRationExplorationRepository,
    private val biblioRefRepository: BiblioRefRepository
) : ViewModel() {

    /** Bibliographie de l'application : une valeur saisie peut en citer une référence. */
    val bibliographie: StateFlow<List<BiblioRef>> =
        biblioRefRepository.getAllBiblioRefs()
            .catch { e -> AppLog.w(JOURNAL, "bibliographie illisible : ${e.message}") }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _references = MutableStateFlow<List<ReferenceEv>>(emptyList())

    /** Référentiels généraux (hors maladies). */
    val references: StateFlow<List<ReferenceEv>> = _references.asStateFlow()

    private val _parametres = MutableStateFlow(ParametresFabrication())
    val parametres: StateFlow<ParametresFabrication> = _parametres.asStateFlow()

    /** Courbes de température du procédé saisi ; null tant qu'une étape est incomplète. */
    val profil: StateFlow<ProfilThermique?> =
        _parametres.map { it.procede }.distinctUntilChanged().map(::simuler)
            .stateIn(viewModelScope, SharingStarted.Eagerly, simuler(_parametres.value.procede))

    private val _resultat = MutableStateFlow<ResultatFabrication?>(null)
    val resultat: StateFlow<ResultatFabrication?> = _resultat.asStateFlow()

    private val _parametresDuResultat = MutableStateFlow<ParametresFabrication?>(null)

    /** Saisie qui a donné le résultat affiché (pour signaler un résultat périmé). */
    val parametresDuResultat: StateFlow<ParametresFabrication?> = _parametresDuResultat.asStateFlow()

    private val _calculEnCours = MutableStateFlow(false)
    val calculEnCours: StateFlow<Boolean> = _calculEnCours.asStateFlow()

    private val _erreur = MutableStateFlow<String?>(null)
    val erreur: StateFlow<String?> = _erreur.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _fabrications = MutableStateFlow<List<FabricationResumee>?>(null)

    /** Fabrications enregistrées, la plus récente d'abord ; null tant qu'elles ne sont pas lues. */
    val fabrications: StateFlow<List<FabricationResumee>?> = _fabrications.asStateFlow()

    private val _etape = MutableStateFlow<EtapeAtelier?>(null)

    /** Étape affichée ; null : l'accueil. Gardée quand on quitte l'écran. */
    val etape: StateFlow<EtapeAtelier?> = _etape.asStateFlow()

    private val _ouverte = MutableStateFlow(false)

    /** Une fabrication est commencée ou ouverte : l'accueil propose de la reprendre. */
    val ouverte: StateFlow<Boolean> = _ouverte.asStateFlow()

    /** Saisie telle qu'elle a été commencée, ouverte ou enregistrée ; null : il n'en reste de copie nulle part. */
    private val reference = MutableStateFlow<FabricationJson?>(null)

    /** Des changements ne sont pas enregistrés. */
    val modifiee: StateFlow<Boolean> =
        combine(_parametres, reference) { p, r -> p.versJson() != r }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _fabricationCourante = MutableStateFlow<ExplorationEnregistree?>(null)
    val fabricationCourante: StateFlow<ExplorationEnregistree?> = _fabricationCourante.asStateFlow()

    private val _alimentEnregistre = MutableStateFlow<AlimentEv?>(null)

    /** Dernier produit fini enregistré parmi les aliments, issu du résultat affiché. */
    val alimentEnregistre: StateFlow<AlimentEv?> = _alimentEnregistre.asStateFlow()

    /** Aliments du catalogue. */
    val aliments: Flow<List<AlimentEv>> = foodRepository.observeAllFoods()

    private val _revision = MutableStateFlow(0)

    /** Change quand des valeurs sont remplacées autrement que par leur champ : les champs les relisent. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private var calcul: Job? = null

    /** Un second appui sur « enregistrer » pendant l'écriture ajouterait l'aliment deux fois. */
    private val enregistrementEnCours = MutableStateFlow(false)

    /** Identifiant du produit affiché, par nom, quand il s'exporte sans avoir été enregistré. */
    private val uuidExports = mutableMapOf<String, String>()

    private val citations = CitationsFabrication(biblioRefRepository)

    /** Lit les référentiels et les fabrications enregistrées. */
    fun ouvrir() {
        lancer("multiration.erreur.lecture") { rechargerListe() }
        // À part : les référentiels complets sont longs à lire, l'accueil n'en a pas besoin
        lancer("multiration.erreur.lecture") { chargerReferences() }
    }

    /**
     * Lance [action] ; son échec s'affiche avec le texte [cleErreur]. [enCours] est vrai pendant ce temps, sauf
     * si l'action est annulée : qui l'annule le règle.
     */
    private fun lancer(
        cleErreur: String, enCours: MutableStateFlow<Boolean>? = null, action: suspend () -> Unit
    ): Job {
        enCours?.value = true
        return viewModelScope.launch {
            try {
                action()
            } catch (e: FabricationException) {
                _erreur.value = translate("fabrication.erreur.${e.cle}", *e.arguments.toTypedArray())
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _erreur.value = translate(cleErreur, e.messageLisible())
            } finally {
                if (isActive) enCours?.value = false
            }
        }
    }

    /** Les champs relisent leur valeur : elle a changé autrement que par la frappe. */
    private fun relireChamps() = _revision.update { it + 1 }

    private suspend fun chargerReferences() {
        _references.value = referenceEvRepository.getAllReferenceEv().filter { !it.maladie }
            .sortedWith(compareBy({ it.espece.name }, { it.nom }))
    }

    private suspend fun rechargerListe() {
        val explorations = explorationRepository.getAllExplorations()
        _fabrications.value = withContext(AppDispatchers.Default) {
            explorations.filter { FabricationJson.estFabrication(it) }.map(::resumer)
        }
    }

    /** Résumé de l'accueil ; une fabrication illisible y reste, sans son contenu. */
    private fun resumer(f: ExplorationEnregistree): FabricationResumee {
        val json = try {
            FabricationJson.depuisJson(f.configurationJson)
        } catch (e: SerializationException) {
            AppLog.w(JOURNAL, "fabrication illisible : ${e.message}")
            null
        }
        val procede = json?.versParametres(emptyMap(), emptySet())?.first?.procede
        return FabricationResumee(
            uuid = f.uuid,
            nom = f.nom,
            espece = Espece.depuisCode(f.espece),
            nombreMatieres = json?.matieres?.size ?: 0,
            temperatures = procede?.let(::temperaturesEtapes).orEmpty(),
            updatedAt = f.updatedAt
        )
    }

    /** Température la plus haute du produit à chaque étape ; vide si le procédé est incomplet. */
    fun temperaturesEtapes(procede: ProcedeFabrication): List<Double> =
        simuler(procede)?.let { profil -> profil.etapes.indices.map { profil.temperatureMax(it) } }.orEmpty()

    // Accueil et étapes de l'atelier

    /** Nouvelle fabrication de ce type ; les animaux de la précédente sont gardés. */
    fun commencer(type: ProcedeType) {
        installer(ParametresFabrication(animaux = _parametres.value.animaux, procede = procedeType(type)), null)
        _etape.value = EtapeAtelier.ANIMAUX
    }

    /** Remplace toute la saisie par [p], telle qu'elle est dans la [fabrication] enregistrée ; null : pas encore. */
    private fun installer(p: ParametresFabrication, fabrication: ExplorationEnregistree?) {
        annulerCalcul()
        effacerErreur()
        effacerMessage()
        _parametres.value = p
        reference.value = p.versJson()
        relireChamps()
        _resultat.value = null
        _parametresDuResultat.value = null
        _alimentEnregistre.value = null
        _fabricationCourante.value = fabrication
        _ouverte.value = true
    }

    /** Affiche une étape ; la dernière calcule la formule si elle manque ou si la saisie a changé. */
    fun allerA(etape: EtapeAtelier) {
        _etape.value = etape
        val perime = _parametresDuResultat.value != _parametres.value
        if (etape == EtapeAtelier.RESULTAT && perime && problemes().isEmpty()) lancerCalcul()
    }

    /** Reprend la fabrication en cours là où il reste quelque chose à compléter, sinon à son résultat. */
    fun reprendre() = allerA(etapeIncomplete() ?: EtapeAtelier.RESULTAT)

    /** Retour à l'accueil : la saisie en cours reste en mémoire. */
    fun retourAccueil() {
        _etape.value = null
    }

    /** Première étape où il manque quelque chose ; null si tout est prêt. */
    fun etapeIncomplete(p: ParametresFabrication = _parametres.value): EtapeAtelier? =
        problemesParEtape(p).entries.firstOrNull { it.value.isNotEmpty() }?.key

    // Saisie

    /** Change la saisie ; un calcul déjà fait reste affiché, signalé comme périmé. */
    fun modifier(transformation: (ParametresFabrication) -> ParametresFabrication) = _parametres.update(transformation)

    /** Change les animaux à nourrir. */
    fun modifierAnimaux(transformation: (ParametresExploration) -> ParametresExploration) =
        modifier { it.copy(animaux = transformation(it.animaux)) }

    /** Changer d'espèce retire les référentiels d'une autre espèce de la sélection. */
    fun choisirEspece(espece: Espece) = modifierAnimaux { a ->
        val autorises = _references.value.filter { it.espece.memeEspece(espece) }.map { it.uuid }.toSet()
        a.copy(
            espece = espece,
            referenceIds = a.referenceIds.intersect(autorises),
            variables = if (espece == a.espece) a.variables else emptyMap()
        )
    }

    /** Reprend les animaux de l'exploration et ajoute ses aliments aux matières premières. */
    fun reprendreExploration(exploration: ParametresExploration) {
        modifier {
            it.copy(
                animaux = exploration.copy(
                    listes = emptyMap(), cibles = emptyMap(), doseMinimale = emptyMap(), pasArrondiManuel = emptyMap()
                )
            )
        }
        ajouterMatieres(exploration.listes.values.flatten().distinctBy { it.uuid })
    }

    /** Ajoute une matière première, si elle n'y est pas. */
    fun ajouterMatiere(aliment: AlimentEv) = ajouterMatieres(listOf(aliment))

    /** Ajoute des matières premières ; l'étape d'entrée proposée dépend de leur teneur en lipides. */
    private fun ajouterMatieres(aliments: List<AlimentEv>) {
        if (aliments.isEmpty()) return
        modifier { p ->
            val presentes = p.matieres.map { it.aliment.uuid }.toSet()
            val nouvelles = aliments.filter { it.uuid !in presentes }
            p.copy(matieres = p.matieres + nouvelles.map {
                MatiereSaisie(it, etapeId = etapeProposee(it, p.procede.etapes))
            })
        }
        // La liste d'aliments peut venir sans toutes ses valeurs : relire la fiche complète
        lancer("multiration.erreur.lecture") {
            val complets = foodRepository.getFoodsByUuids(aliments.map { it.uuid })
            modifier { p ->
                p.copy(matieres = p.matieres.map { m ->
                    val complet = complets[m.aliment.uuid] ?: return@map m
                    val inchangee = m.etapeId == etapeProposee(m.aliment, p.procede.etapes)
                    m.copy(
                        aliment = complet,
                        etapeId = if (inchangee) etapeProposee(complet, p.procede.etapes) else m.etapeId
                    )
                })
            }
        }
    }

    /** Retire une matière première. */
    fun retirerMatiere(alimentId: String) =
        modifier { p -> p.copy(matieres = p.matieres.filterNot { it.aliment.uuid == alimentId }) }

    /** Change les bornes, la part, le prix ou l'étape d'entrée d'une matière première. */
    fun modifierMatiere(alimentId: String, transformation: (MatiereSaisie) -> MatiereSaisie) = modifier { p ->
        p.copy(matieres = p.matieres.map { if (it.aliment.uuid == alimentId) transformation(it) else it })
    }

    /** Reporte la formule calculée dans les parts souhaitées. */
    fun reprendreFormule() {
        val recette = _resultat.value?.recette ?: return
        val parts = recette.associate { it.matiere.aliment.uuid to arrondirA(it.part, 3) }
        modifier { p -> p.copy(matieres = p.matieres.map { it.copy(cible = parts[it.aliment.uuid] ?: it.cible) }) }
        relireChamps()
        _message.value = translate("fabrication.message.formuleReprise")
    }

    // Procédé

    /** Remplace les étapes par celles d'un procédé type et réaffecte les matières premières. */
    fun choisirProcede(type: ProcedeType) {
        val procede = procedeType(type)
        // Une perte saisie par étape n'a plus de sens quand les étapes changent toutes
        val perdues = _parametres.value.cinetiques.filter { it.mode == ModePerte.PAR_ETAPE && it.perteSaisie }
        modifier { p ->
            p.copy(
                procede = procede,
                matieres = p.matieres.map { it.copy(etapeId = etapeProposee(it.aliment, procede.etapes)) },
                cinetiques = p.cinetiques.map {
                    if (it.mode == ModePerte.PAR_ETAPE) qualifier(it, it.calculee())
                    else it.copy(pertesEtapes = emptyMap())
                }
            )
        }
        relireChamps()
        if (perdues.isNotEmpty()) _message.value = translate(
            "fabrication.message.pertesEtapesRetirees", perdues.joinToString { nomNutriment(it.nutriment) }
        )
    }

    /** Procédé type encore intact, ou null si une étape a été changée. */
    fun procedeIntact(procede: ProcedeFabrication): ProcedeType? {
        val saisi = procede.sansIdentifiants()
        return PROCEDES_TYPES.entries.firstOrNull { it.value == saisi }?.key
    }

    /** Change la température des matières premières à l'entrée (°C). */
    fun modifierTemperatureInitiale(valeur: Double) =
        modifier { it.copy(procede = it.procede.copy(temperatureInitiale = valeur)) }

    /** Change une étape du procédé. */
    fun modifierEtape(id: String, transformation: (EtapeFabrication) -> EtapeFabrication) = modifierEtapes { etapes ->
        etapes.map { if (it.id == id) transformation(it) else it }
    }

    /** Ajoute une étape à la fin, réglée comme dans le premier procédé type qui en a une. */
    fun ajouterEtape(type: TypeEtape) = modifierEtapes { etapes ->
        val modele = ProcedeType.entries.firstNotNullOfOrNull { p -> procedeType(p).etapes.find { it.type == type } }
        val consigne = if (type == TypeEtape.CONGELATION) -20.0 else 20.0
        etapes + (modele ?: EtapeFabrication(type = type, consigne = consigne, duree = 60.0, inertie = 20.0))
    }

    /** Avance ou recule une étape de [decalage] rangs, si elle reste dans le procédé. */
    fun deplacerEtape(id: String, decalage: Int) = modifierEtapes { etapes ->
        val de = etapes.indexOfFirst { it.id == id }
        val vers = de + decalage
        if (de < 0 || vers !in etapes.indices) etapes
        else etapes.toMutableList().apply { add(vers, removeAt(de)) }
    }

    /** Les matières d'une étape retirée reviennent à la première ; ses pertes saisies partent avec elle. */
    fun retirerEtape(id: String) = modifier { p ->
        val etapes = p.procede.etapes.filterNot { it.id == id }
        p.copy(
            procede = p.procede.copy(etapes = etapes).let { if (it.etapeMesures == id) it.sansMesures() else it },
            matieres = p.matieres.map { if (it.etapeId == id) it.copy(etapeId = etapes.firstOrNull()?.id) else it },
            cinetiques = p.cinetiques.map {
                if (id in it.pertesEtapes) qualifier(it, it.copy(pertesEtapes = it.pertesEtapes - id)) else it
            }
        )
    }

    /** Produit présent à une étape ; [calculee] faux : composition d'un aliment courant, faute de formule. */
    data class ProduitEtape(val composition: CompositionProduit, val calculee: Boolean)

    /**
     * Le produit de la dernière formule calculée, à l'humidité de l'étape [id] ; à défaut, un aliment courant à
     * l'humidité saisie.
     */
    fun produitAEtape(id: String): ProduitEtape {
        val resultat = _resultat.value
        val rang = resultat?.configuration?.procede?.etapes?.indexOfFirst { it.id == id } ?: -1
        val calculee = if (rang >= 0) resultat?.produit?.let(::compositionThermique) else null
        val humidite = if (calculee != null) resultat?.bilan?.getOrNull(rang)?.humidite else humiditeSaisie(id)
        val composition = calculee
            ?: if (humidite != null && humidite < HUMIDITE_SEC) CompositionProduit.CROQUETTE
            else CompositionProduit.HUMIDE
        val ajustee = humidite?.takeIf { it in CompositionProduit.HUMIDITES_ACCEPTEES }
            ?.let(composition::avecHumidite) ?: composition
        return ProduitEtape(ajustee, calculee != null)
    }

    /** Dernière humidité (%) visée jusqu'à l'étape [id] ; null si aucune ne l'est. */
    private fun humiditeSaisie(id: String): Double? {
        val etapes = _parametres.value.procede.etapes
        return etapes.take(etapes.indexOfFirst { it.id == id } + 1).mapNotNull { it.humiditeSortie }.lastOrNull()
    }

    /** Inertie et retard de l'étape [id] d'après l'emballage ; null si une saisie manque. */
    fun penetrationEtape(
        id: String,
        forme: FormeEmballage,
        dimensions: List<Double>,
        composition: CompositionProduit,
        milieu: MilieuEchange
    ): Penetration? {
        val procede = _parametres.value.procede
        val rang = procede.etapes.indexOfFirst { it.id == id }
        val etape = procede.etapes.getOrNull(rang) ?: return null
        // Le produit arrive à la température où l'étape d'avant tend à l'amener
        val depart = procede.etapes.getOrNull(rang - 1)?.consigne ?: procede.temperatureInitiale
        return penetrationEmballage(forme, dimensions, composition, depart, etape.consigne, milieu)
    }

    /** Reporte sur des étapes (par identifiant) l'inertie et le retard d'un emballage. */
    fun reglerPenetration(reglages: Map<String, Penetration>) {
        modifierEtapes { etapes ->
            etapes.map { e ->
                val reglage = reglages[e.id] ?: return@map e
                e.copy(
                    inertie = arrondirA(reglage.inertie, 1),
                    retard = arrondirA(reglage.retard, 2),
                    tempsCongelation = reglage.congelation?.let { arrondirA(it, 1) } ?: e.tempsCongelation
                )
            }
        }
        relireChamps()
    }

    /** Réglage de l'étape d'après des températures relevées au cœur ; rien ne change avant [appliquerCalage]. */
    fun caler(id: String, mesures: List<MesureTemperature>): Calage? =
        calerSurMesures(_parametres.value.procede, id, mesures)

    /** Retient le procédé d'un [calage], avec ses relevés. */
    fun appliquerCalage(calage: Calage) {
        modifier { it.copy(procede = calage.procede) }
        relireChamps()
        _message.value = translate("fabrication.message.calage")
    }

    /** Retire les relevés ; l'inertie et le retard qu'ils ont donnés restent. */
    fun retirerMesures() = modifier { it.copy(procede = it.procede.sansMesures()) }

    private fun ProcedeFabrication.sansMesures() = copy(mesures = emptyList(), etapeMesures = null)

    private fun modifierEtapes(transformation: (List<EtapeFabrication>) -> List<EtapeFabrication>) =
        modifier { it.copy(procede = it.procede.copy(etapes = transformation(it.procede.etapes))) }

    private fun simuler(procede: ProcedeFabrication): ProfilThermique? =
        if (procede.etapes.isNotEmpty() && procede.calculable) simulerProcede(procede) else null

    /** Bactéries : avec la formule calculée si elle est à jour, sinon d'après le seul procédé saisi. */
    fun bacteries(
        p: ParametresFabrication, profil: ProfilThermique, resultat: ResultatFabrication?
    ): AnalyseBacteries {
        val aJour = resultat?.takeIf {
            it.configuration.procede == p.procede && it.configuration.contaminationDepart == p.contaminationDepart
        }
        return aJour?.bacteries ?: AnalyseBacteries.analyser(
            profil,
            AnalyseBacteries.humidites(p.procede.etapes, bilan = null),
            p.matieres.map { it.nom to p.rangEtape(it) },
            p.contaminationDepart.takeIf { it.isFinite() } ?: AnalyseBacteries.CONTAMINATION_PROPOSEE
        )
    }

    // Cinétiques

    /**
     * Une valeur modifiée n'est plus celle de la publication : elle passe en « saisie » ; revenue
     * à la valeur proposée, elle retrouve sa source.
     */
    fun modifierCinetique(nutriment: String, transformation: (CinetiqueNutriment) -> CinetiqueNutriment) =
        modifier { p ->
            p.copy(cinetiques = p.cinetiques.map {
                if (it.nutriment != nutriment) it else qualifier(it, transformation(it))
            })
        }

    /** [apres] avec la fiabilité qui convient : inchangée, celle de la proposition, ou « saisie ». */
    private fun qualifier(avant: CinetiqueNutriment, apres: CinetiqueNutriment): CinetiqueNutriment {
        fun valeurs(x: CinetiqueNutriment) = (if (x.perteSaisie) x else x.calculee())
            .copy(active = true, fiabilite = FiabiliteCinetique.SAISIE, biblioRefId = null, note = "")
        val defaut = CinetiqueNutriment.proposee(apres.nutriment)
        return when {
            valeurs(apres) == valeurs(avant) -> apres
            defaut != null && valeurs(apres) == valeurs(defaut) -> apres.copy(fiabilite = defaut.fiabilite)
            else -> apres.copy(fiabilite = FiabiliteCinetique.SAISIE)
        }
    }

    /** Réglage de perte d'un nutriment ; à défaut, celui d'un nutriment que l'application considère comme stable. */
    fun cinetiqueDe(nutriment: String): CinetiqueNutriment =
        _parametres.value.cinetiques.firstOrNull { it.nutriment == nutriment }
            ?: CinetiqueNutriment(nutriment, dReference = null)

    /** Applique la perte choisie dans les résultats, puis recalcule la formule avec elle. */
    fun appliquerPerte(cinetique: CinetiqueNutriment) {
        if (!cinetique.valable) return
        val active = cinetique.copy(active = true)
        val calculable = active.dReference != null || active.perteExtrusion > 0.0 || active.pertePressage > 0.0
        // Aucune perte pour un nutriment déjà considéré comme stable : rien à retenir
        val utile = (active.perteTotale ?: 0.0) > 0.0 || active.pertesEtapes.values.any { it > 0.0 } ||
            (active.mode != ModePerte.TOTALE && calculable)
        if (_parametres.value.cinetiques.any { it.nutriment == active.nutriment })
            modifierCinetique(active.nutriment) { active }
        else if (utile)
            modifier { it.copy(cinetiques = it.cinetiques + active.copy(fiabilite = FiabiliteCinetique.SAISIE)) }
        relireChamps()
        lancerCalcul()
    }

    /** Ajoute à la bibliographie de l'application les publications utilisées qui n'y sont pas. */
    fun copierPublications() {
        val p = _parametres.value
        lancer("commun.enregistrementImpossible") {
            val (_, ajoutees) = citations.publications(p)
            _message.value = translate("fabrication.publications.copiees", ajoutees.toString())
        }
    }

    /** Ajoute la perte à la chaleur d'un nutriment, à régler. */
    fun ajouterCinetique(nutriment: Nutrient) = modifier { p ->
        if (p.cinetiques.any { it.nutriment == nutriment.label }) p
        else p.copy(cinetiques = p.cinetiques + CinetiqueNutriment(nutriment.label, dReference = 500.0))
    }

    /** Retire la perte d'un nutriment (label) : il compte comme stable. */
    fun retirerCinetique(nutriment: String) =
        modifier { p -> p.copy(cinetiques = p.cinetiques.filterNot { it.nutriment == nutriment }) }

    /** Remet les pertes proposées par l'application. */
    fun retablirCinetiques() {
        modifier { it.copy(cinetiques = CinetiqueNutriment.PAR_DEFAUT) }
        relireChamps()
    }

    // Calcul

    /** Ce qui empêche de lancer le calcul (vide = prêt). */
    fun problemes(p: ParametresFabrication = _parametres.value): List<String> = problemesParEtape(p).values.flatten()

    /** Ce qui manque, rangé par étape où le compléter. */
    fun problemesParEtape(p: ParametresFabrication = _parametres.value): Map<EtapeAtelier, List<String>> =
        problemesParEtape(p, _references.value)

    /** Calcule la formule de la saisie actuelle, ou affiche ce qui l'empêche. */
    fun lancerCalcul() {
        val p = _parametres.value
        val problemes = problemes(p)
        if (problemes.isNotEmpty()) {
            _erreur.value = problemes.joinToString(" ")
            return
        }
        calcul?.cancel()
        effacerErreur()
        effacerMessage()
        calcul = lancer("multiration.erreur.calcul", _calculEnCours) {
            val r = withContext(AppDispatchers.Default) {
                val complets = foodRepository.getFoodsByUuids(p.matieres.map { it.aliment.uuid })
                FabricantAliment(equations).fabriquer(p.configuration(_references.value, complets))
            }
            // Le résultat en dernier : qui le voit peut aussitôt l'enregistrer ou l'exporter
            uuidExports.clear()
            _alimentEnregistre.value = null
            _parametresDuResultat.value = p
            _resultat.value = r
        }
    }

    // Produit fini parmi les aliments

    /**
     * Enregistre le produit fini comme aliment complet. Une teneur partielle (matière première non
     * renseignée, comptée pour zéro) n'est gardée que si [avecPartielles] ; elle est alors nommée
     * dans la liste d'ingrédients de la fiche. [citerPublications] rattache à la fiche les
     * publications des pertes à la chaleur.
     */
    fun enregistrerAliment(nom: String, avecPartielles: Boolean, citerPublications: Boolean = false) {
        val r = _resultat.value ?: return
        val p = _parametresDuResultat.value ?: return
        val nomPropre = nomSaisi(nom) ?: return
        if (enregistrementEnCours.value) return
        lancer("commun.enregistrementImpossible", enregistrementEnCours) {
            val publications = if (citerPublications) citations.publications(p).first else emptyList()
            val aliment = alimentFini(r, genUUID(), nomPropre, avecPartielles, publications)
            foodRepository.insertFood(aliment)
            _alimentEnregistre.value = aliment
        }
    }

    /** [nom] sans ses espaces de bord ; null, erreur affichée, s'il n'en reste rien. */
    private fun nomSaisi(nom: String): String? = nom.trim().ifEmpty {
        _erreur.value = translate("multiration.erreur.nomManquant")
        null
    }

    /**
     * Prépare l'export du produit fini, sans rien écrire dans la base ; null si c'est impossible
     * ([erreur] dit pourquoi). Exporté deux fois sous le même nom, ou enregistré puis exporté,
     * l'aliment garde le même identifiant : le réimporter met à jour la fiche au lieu d'en ajouter une.
     */
    suspend fun preparerExport(
        nom: String, format: FormatAlimentFini, avecPartielles: Boolean, citerPublications: Boolean
    ): ExportAlimentFini? {
        val r = _resultat.value ?: return null
        val p = _parametresDuResultat.value ?: return null
        val nomPropre = nomSaisi(nom) ?: return null
        return try {
            withContext(AppDispatchers.Default) {
                val publications =
                    if (citerPublications) citations.publications(p, enregistrer = false).first else emptyList()
                val uuid = _alimentEnregistre.value?.takeIf { it.nom == nomPropre }?.uuid
                    ?: uuidExports.getOrPut(nomPropre) { genUUID() }
                exporterAlimentFini(r, alimentFini(r, uuid, nomPropre, avecPartielles, publications), format)
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            signalerEchecExport(e)
            null
        }
    }

    /** Annonce que la plateforme a écrit l'aliment [nom]. */
    fun signalerExport(nom: String) {
        _message.value = translate("fabrication.message.exporte", nom.trim())
    }

    /** Annonce que l'aliment n'a pas pu être écrit. */
    fun signalerEchecExport(e: Exception) {
        AppLog.w(JOURNAL, "export impossible : ${e.message}")
        _erreur.value = translate("fabrication.erreur.export", e.messageLisible())
    }

    // Fabrications enregistrées

    /** Enregistre la saisie sous ce [nom], à la place de la fabrication ouverte sauf si [commeNouvelle]. */
    fun enregistrerFabrication(nom: String, commeNouvelle: Boolean = false) {
        val nomPropre = nomSaisi(nom) ?: return
        val p = _parametres.value
        val json = p.versJson()
        val fabrication = ExplorationEnregistree(
            uuid = _fabricationCourante.value?.uuid.takeIf { !commeNouvelle } ?: genUUID(),
            nom = nomPropre,
            espece = p.animaux.espece.name,
            configurationJson = json.versJson(),
            updatedAt = maintenantMs()
        )
        lancer("commun.enregistrementImpossible") {
            explorationRepository.saveExploration(fabrication)
            reference.value = json
            _fabricationCourante.value = fabrication
            _message.value = translate("fabrication.message.enregistree", nomPropre)
            rechargerListe()
        }
    }

    /** Ouvre une fabrication enregistrée là où il reste quelque chose à compléter, sinon à son résultat. */
    fun chargerFabrication(uuid: String) {
        lancer("multiration.erreur.chargement") {
            val fabrication = explorationRepository.getExplorationById(uuid) ?: return@lancer
            val json = FabricationJson.depuisJson(fabrication.configurationJson)
            if (Espece.depuisCode(json.espece) == Espece.INCONNUE) {
                _erreur.value = translate("espece.inconnue.outil", json.espece)
                return@lancer
            }
            if (_references.value.isEmpty()) chargerReferences()
            val aliments = foodRepository.getFoodsByUuids(json.matieres.map { it.alimentId }.distinct())
            val (parametres, referencesPerdues, alimentsPerdus) =
                json.versParametres(aliments, _references.value.map { it.uuid }.toSet())
            installer(parametres, fabrication)
            reprendre()
            if (referencesPerdues + alimentsPerdus > 0) _erreur.value = translate(
                "fabrication.message.introuvables", referencesPerdues.toString(), alimentsPerdus.toString()
            )
        }
    }

    /** Supprime une fabrication enregistrée. */
    fun supprimerFabrication(uuid: String) {
        lancer("multiration.erreur.suppression") {
            explorationRepository.deleteExploration(uuid)
            if (_fabricationCourante.value?.uuid == uuid) {
                // Ouverte avec des changements : ils restent à l'écran, à enregistrer sous un nouveau nom
                _ouverte.value = modifiee.value
                reference.value = null
                _fabricationCourante.value = null
            }
            rechargerListe()
        }
    }

    private fun annulerCalcul() {
        calcul?.cancel()
        _calculEnCours.value = false
    }

    /** Referme le bandeau d'erreur. */
    fun effacerErreur() {
        _erreur.value = null
    }

    /** Referme le bandeau de confirmation. */
    fun effacerMessage() {
        _message.value = null
    }

    /** Résultat affiché, pour un tableur ; vide sans résultat. */
    fun csvFabrication(): String {
        val r = _resultat.value ?: return ""
        return csvFabrication(r, _parametresDuResultat.value?.traces(bibliographie.value).orEmpty())
    }

    private companion object {
        const val JOURNAL = "FabricationAliment"

        /** Au-dessous de cette humidité (%), l'aliment courant est une croquette. */
        const val HUMIDITE_SEC = 40.0

        /** Procédés types comparables à une saisie. */
        val PROCEDES_TYPES = ProcedeType.entries.associateWith { procedeType(it).sansIdentifiants() }

        fun ProcedeFabrication.sansIdentifiants() = copy(etapes = etapes.map { it.copy(id = "") })
    }
}
