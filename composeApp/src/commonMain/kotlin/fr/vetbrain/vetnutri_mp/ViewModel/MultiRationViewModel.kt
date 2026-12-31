package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.CaseEquilibre
import fr.vetbrain.vetnutri_mp.Data.CibleExploration
import fr.vetbrain.vetnutri_mp.Data.ConfigurationExploration
import fr.vetbrain.vetnutri_mp.Data.ConfigurationExplorationJson
import fr.vetbrain.vetnutri_mp.Data.CorrectionRationExploration
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.ExplorateurMultiration
import fr.vetbrain.vetnutri_mp.Data.ExplorationEnregistree
import fr.vetbrain.vetnutri_mp.Data.ExplorationException
import fr.vetbrain.vetnutri_mp.Data.FabricationJson
import fr.vetbrain.vetnutri_mp.Data.LigneCorrectionExploration
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ResultatExploration
import fr.vetbrain.vetnutri_mp.Data.RoleExploration
import fr.vetbrain.vetnutri_mp.Data.ScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.SyntheseExploration
import fr.vetbrain.vetnutri_mp.Data.adjustmentNeedMultiplier
import fr.vetbrain.vetnutri_mp.Data.appliquerCorrectionsExploration
import fr.vetbrain.vetnutri_mp.Data.casesPourCombinaison
import fr.vetbrain.vetnutri_mp.Data.cleScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.copierRationExploration
import fr.vetbrain.vetnutri_mp.Data.grilleExploration
import fr.vetbrain.vetnutri_mp.Data.rolesExplorationActifs
import fr.vetbrain.vetnutri_mp.Data.synthetiserExploration
import fr.vetbrain.vetnutri_mp.Data.texteVariablesManquantes
import fr.vetbrain.vetnutri_mp.Data.variablesSupplementaires
import fr.vetbrain.vetnutri_mp.Data.versJson
import fr.vetbrain.vetnutri_mp.Data.versParametres
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.MultiRationExplorationRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Exploration multiration : configuration de la grille (référentiels × poids × K), des six listes
 * d'ingrédients et des cibles, calcul de toutes les rations et ouverture d'une ration (ou d'une
 * case entière) dans une vue ration autonome en mémoire.
 */
class MultiRationViewModel(
        private val foodRepository: FoodRepository,
        private val referenceEvRepository: ReferenceEvRepositoryInterface,
        val equations: EquationSource,
        private val explorationRepository: MultiRationExplorationRepository,
        preferencesRepository: PreferencesRepository
) : ViewModel() {

    /** Préférences de l'application (mode d'affichage des besoins dans le détail d'un nutriment) */
    val preferences: StateFlow<PreferencesApplication?> = preferencesRepository.preferencesFlow

    init {
        viewModelScope.launch { preferencesRepository.getLoadedPreferences() }
    }

    /** Rations calculées sur le nombre prévu. */
    data class Progression(val faits: Int, val total: Int)

    private val _references = MutableStateFlow<List<ReferenceEv>>(emptyList())
    /** Référentiels généraux (hors maladies). */
    val references: StateFlow<List<ReferenceEv>> = _references.asStateFlow()

    private val _parametres = MutableStateFlow(ParametresExploration())
    val parametres: StateFlow<ParametresExploration> = _parametres.asStateFlow()

    private val _resultat = MutableStateFlow<ResultatExploration?>(null)
    val resultat: StateFlow<ResultatExploration?> = _resultat.asStateFlow()

    /** Paramètres ayant produit le résultat affiché (pour signaler un résultat périmé). */
    private val _parametresDuResultat = MutableStateFlow<ParametresExploration?>(null)
    val parametresDuResultat: StateFlow<ParametresExploration?> = _parametresDuResultat.asStateFlow()

    private val _progression = MutableStateFlow<Progression?>(null)
    val progression: StateFlow<Progression?> = _progression.asStateFlow()

    private val _erreur = MutableStateFlow<String?>(null)
    val erreur: StateFlow<String?> = _erreur.asStateFlow()

    private val _caseSelectionnee = MutableStateFlow<CaseEquilibre?>(null)
    val caseSelectionnee: StateFlow<CaseEquilibre?> = _caseSelectionnee.asStateFlow()

    private val _synthese = MutableStateFlow(SyntheseExploration.VIDE)
    /** Classement des combinaisons et seuils limitants du résultat affiché. */
    val synthese: StateFlow<SyntheseExploration> = _synthese.asStateFlow()

    private val _combinaisonFiltre = MutableStateFlow<Int?>(null)
    /** Combinaison dont la carte affiche les zones (null = toutes les combinaisons). */
    val combinaisonFiltre: StateFlow<Int?> = _combinaisonFiltre.asStateFlow()

    private val _casesAffichees = MutableStateFlow<List<CaseEquilibre>>(emptyList())
    /** Cases de la carte, limitées à [combinaisonFiltre] s'il est choisi. */
    val casesAffichees: StateFlow<List<CaseEquilibre>> = _casesAffichees.asStateFlow()

    private val _scenarioSelectionne = MutableStateFlow<ScenarioExploration?>(null)
    val scenarioSelectionne: StateFlow<ScenarioExploration?> = _scenarioSelectionne.asStateFlow()

    /** Corrections faites à la main sur les rations de l'exploration ouverte, réappliquées à chaque calcul. */
    private var corrections = emptyList<CorrectionRationExploration>()

    private val _enregistrementCorrections = MutableStateFlow(false)
    val enregistrementCorrections: StateFlow<Boolean> = _enregistrementCorrections.asStateFlow()

    private val _rationsOuvertes = MutableStateFlow<List<ScenarioExploration>>(emptyList())
    /** Rations ouvertes dans l'analyse, modifiables sans effet sur le résultat affiché. */
    val rationsOuvertes: StateFlow<List<ScenarioExploration>> = _rationsOuvertes.asStateFlow()

    private val _explorations = MutableStateFlow<List<ExplorationEnregistree>>(emptyList())
    /** Configurations enregistrées en base, la plus récente d'abord. */
    val explorations: StateFlow<List<ExplorationEnregistree>> = _explorations.asStateFlow()

    private val _explorationCourante = MutableStateFlow<ExplorationEnregistree?>(null)
    /** Configuration enregistrée en cours d'édition (null = nouvelle). */
    val explorationCourante: StateFlow<ExplorationEnregistree?> = _explorationCourante.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** Information non bloquante (enregistrement, chargement). */
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Aliments du catalogue (version observée par le repository). */
    val aliments: Flow<List<AlimentEv>> = foodRepository.observeAllFoods()

    private var calcul: Job? = null

    /** Lance [action] ; un échec s'affiche avec le texte [cleErreur]. */
    private fun lancer(cleErreur: String, action: suspend () -> Unit): Job =
            viewModelScope.launch {
                try {
                    action()
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    AppLog.e("MultiRationViewModel", cleErreur, e)
                    _erreur.value = translate(cleErreur, e.messageLisible())
                }
            }

    /** Relit les référentiels et les explorations enregistrées, à l'ouverture de l'écran. */
    fun chargerReferences() {
        lancer("multiration.erreur.chargement") { relireReferences() }
        lancer("multiration.erreur.lecture") { relireExplorations() }
    }

    private suspend fun relireReferences() {
        _references.value = referenceEvRepository.getAllReferenceEv()
                .filter { !it.maladie }
                .sortedWith(compareBy({ it.espece.name }, { it.nom }))
    }

    /** Changer d'espèce retire les référentiels d'une autre espèce de la sélection. */
    fun choisirEspece(espece: Espece) = modifierParametres { p ->
        val autorises = _references.value.filter { it.espece.memeEspece(espece) }.map { it.uuid }.toSet()
        p.copy(
                espece = espece,
                referenceIds = p.referenceIds.intersect(autorises),
                variables = if (espece == p.espece) p.variables else emptyMap()
        )
    }

    fun modifierParametres(transformation: (ParametresExploration) -> ParametresExploration) =
            _parametres.update(transformation)

    fun viderListe(role: RoleExploration) = modifierParametres { p ->
        p.copy(listes = p.listes + (role to emptyList()))
    }

    /** Ajoute une liste d'ingrédients supplémentaire, avec la cible et la dose de son rôle. */
    fun ajouterListe(): RoleExploration {
        val role = RoleExploration.supplement()
        modifierParametres { p ->
            p.copy(
                    listes = p.listes + (role to emptyList()),
                    cibles = p.cibles + (role to CibleExploration(role.nutrimentParDefaut)),
                    doseMinimale = p.doseMinimale + (role to role.doseParDefaut),
                    pasArrondiManuel = p.pasArrondiManuel + (role to 0.1)
            )
        }
        return role
    }

    /** Retire une liste supplémentaire ; les listes de base restent. */
    fun retirerListe(role: RoleExploration) {
        if (!role.supplementaire) return
        modifierParametres { p ->
            p.copy(
                    listes = p.listes - role,
                    cibles = p.cibles - role,
                    doseMinimale = p.doseMinimale - role,
                    pasArrondiManuel = p.pasArrondiManuel - role
            )
        }
    }

    fun ajouterAliment(role: RoleExploration, aliment: AlimentEv) = modifierParametres { p ->
        val liste = p.listes[role].orEmpty()
        if (liste.any { it.uuid == aliment.uuid }) p
        else p.copy(listes = p.listes + (role to (liste + aliment)))
    }

    fun retirerAliment(role: RoleExploration, alimentId: String) = modifierParametres { p ->
        p.copy(listes = p.listes + (role to p.listes[role].orEmpty().filterNot { it.uuid == alimentId }))
    }

    /** Changer le nutriment des fibres remet le facteur par défaut (×5 pour la cellulose). */
    fun modifierNutrimentCible(role: RoleExploration, nutriment: Nutrient) =
            modifierCible(role) { copy(nutriment = nutriment, facteur = adjustmentNeedMultiplier(nutriment)) }

    fun modifierNiveauCible(role: RoleExploration, niveau: Reflevel) = modifierCible(role) { copy(niveau = niveau) }

    fun modifierFacteurCible(role: RoleExploration, facteur: Double) = modifierCible(role) { copy(facteur = facteur) }

    private fun modifierCible(role: RoleExploration, changement: CibleExploration.() -> CibleExploration) =
            modifierParametres { p ->
                val actuelle = p.cibles[role] ?: CibleExploration(role.nutrimentParDefaut)
                p.copy(cibles = p.cibles + (role to actuelle.changement()))
            }

    fun modifierDoseMinimale(role: RoleExploration, dose: Double) = modifierParametres { p ->
        p.copy(doseMinimale = p.doseMinimale + (role to dose))
    }

    fun modifierPasArrondi(role: RoleExploration, pas: Double) = modifierParametres { p ->
        p.copy(pasArrondiManuel = p.pasArrondiManuel + (role to pas))
    }

    private fun rolesActifs(p: ParametresExploration): List<RoleExploration> =
            rolesExplorationActifs(p.listes, p.cibles, p.besoinsIgnores)

    /** Nombre de combinaisons d'aliments (un aliment par liste active). */
    fun nombreCombinaisons(p: ParametresExploration): Long =
            rolesActifs(p).fold(1L) { acc, role -> acc * p.listes[role].orEmpty().size }

    /** Nombre de rations à calculer : combinaisons × poids × K × référentiels. */
    fun nombreScenarios(p: ParametresExploration): Long {
        val (poids, k) = grilleExploration(p)
        return nombreCombinaisons(p) * (poids?.size ?: 0) * (k?.size ?: 0) * p.referenceIds.size
    }

    /** Listes actives encore vides (bloquent le calcul). */
    fun listesVides(p: ParametresExploration): List<RoleExploration> =
            rolesActifs(p).filter { p.listes[it].isNullOrEmpty() }

    /** L'onglet Animaux est incomplet : aucun référentiel, grille invalide ou variable d'équation sans valeur. */
    fun animauxIncomplets(p: ParametresExploration): Boolean {
        val (poids, k) = grilleExploration(p)
        return p.referenceIds.isEmpty() || poids == null || k == null ||
                p.texteVariablesManquantes(_references.value) != null
    }

    /** Ce qui empêche de lancer le calcul (vide = prêt). */
    fun problemes(p: ParametresExploration): List<String> = buildList {
        if (p.referenceIds.isEmpty()) {
            add(translate("multiration.probleme.referentiel", p.espece.translateEnum().lowercase()))
        }
        val (poids, k) = grilleExploration(p)
        if (poids == null) add(translate("multiration.probleme.poids"))
        if (k == null) add(translate("multiration.probleme.k"))
        p.texteVariablesManquantes(_references.value)?.let { add(it) }
        val vides = listesVides(p)
        if (vides.isNotEmpty()) {
            add(translate("multiration.probleme.listesVides", vides.joinToString { it.libelle }))
        }
        val limite = p.maxScenarios.toIntOrNull()
        val nombre = nombreScenarios(p)
        if (limite == null || limite <= 0) {
            add(translate("multiration.probleme.limite"))
        } else if (nombre > limite) {
            add(translate("multiration.probleme.depasse", "$nombre", "$limite"))
        }
    }

    /** Calcule toutes les rations de la configuration saisie, corrections comprises ; remplace un calcul en cours. */
    fun lancerCalcul() {
        val p = _parametres.value
        val correctionsDuCalcul = corrections
        val problemes = problemes(p)
        if (problemes.isNotEmpty()) {
            _erreur.value = problemes.joinToString(" ")
            return
        }
        calcul?.cancel()
        calcul = lancer("multiration.erreur.calcul") {
            _erreur.value = null
            _progression.value = Progression(0, nombreScenarios(p).toInt())
            try {
                val (resultat, synthese) = withContext(AppDispatchers.Default) { calculer(p, correctionsDuCalcul) }
                publierResultat(resultat, synthese, combinaison = null)
                _parametresDuResultat.value = p
                _caseSelectionnee.value = null
                _scenarioSelectionne.value = null
            } catch (e: ExplorationException) {
                _erreur.value = e.message
            } finally {
                _progression.value = null
            }
        }
    }

    private suspend fun calculer(
            p: ParametresExploration,
            correctionsDuCalcul: List<CorrectionRationExploration>
    ): Pair<ResultatExploration, SyntheseExploration> {
        // La liste observée n'a pas les valeurs nutritionnelles : aliments relus en entier
        val complets = foodRepository.getFoodsByUuids(p.listes.values.flatten().map { it.uuid }.distinct())
        val (poids, k) = grilleExploration(p)
        val config = ConfigurationExploration(
                references = _references.value.filter { it.espece.memeEspece(p.espece) && it.uuid in p.referenceIds },
                poids = poids.orEmpty(),
                coefficientsK = k.orEmpty(),
                listes = p.listes.mapValues { (_, liste) -> liste.map { complets[it.uuid] ?: it } },
                cibles = p.cibles,
                arrondir = p.arrondir,
                doseMinimale = p.doseMinimale,
                pasArrondiManuel = p.pasArrondiManuel,
                ignorerOptimax = p.ignorerOptimax,
                maxScenarios = p.maxScenarios.toInt(),
                besoinsIgnores = p.besoinsIgnores,
                arrondirAuSuperieur = p.arrondirAuSuperieur,
                variables = variablesSupplementaires(p.variables)
        )
        val initial = ExplorateurMultiration(equations).explorer(config) { faits, total ->
            _progression.value = Progression(faits, total)
        }
        val signature = p.signature()
        return corriger(initial, signature, correctionsDuCalcul.filter { it.configuration == signature })
    }

    /** Résultat [initial] avec ses rations corrigées à la main, et sa synthèse. */
    private suspend fun corriger(
            initial: ResultatExploration,
            signature: String,
            aAppliquer: List<CorrectionRationExploration>
    ): Pair<ResultatExploration, SyntheseExploration> {
        val ids = aAppliquer.flatMap { correction -> correction.aliments.map { it.alimentId } }.distinct()
        val aliments = foodRepository.getFoodsByUuids(ids)
        val corrige = appliquerCorrectionsExploration(
                initial, signature, aAppliquer, aliments, ExplorateurMultiration(equations)
        )
        return corrige to synthetiserExploration(corrige)
    }

    /** Configuration écrite en JSON : une correction ne vaut que pour la configuration qui l'a produite. */
    private fun ParametresExploration.signature(): String = versJson().versJson()

    /** Arrête le calcul en cours ; le résultat précédent reste affiché. */
    fun annulerCalcul() {
        calcul?.cancel()
        _progression.value = null
    }

    fun effacerErreur() {
        _erreur.value = null
    }

    /**
     * Sélectionne une case. Le détail montre toujours toutes les combinaisons de la case ; si la
     * carte est limitée à une combinaison, c'est son scénario qui est présélectionné.
     */
    fun selectionnerCase(case: CaseEquilibre?) {
        val complete = case?.let { c -> _resultat.value?.cases?.firstOrNull { it.memeCellule(c) } } ?: case
        _caseSelectionnee.value = complete
        val filtre = _combinaisonFiltre.value
        _scenarioSelectionne.value =
                complete?.scenarios?.firstOrNull { filtre != null && it.combinaison == filtre }
                        ?: complete?.meilleurScenario
    }

    /** Limite la carte à une combinaison d'aliments (null = toutes). */
    fun filtrerCombinaison(combinaison: Int?) {
        val r = _resultat.value ?: return
        _combinaisonFiltre.value = combinaison
        _casesAffichees.value = casesPourCombinaison(r, combinaison)
        _caseSelectionnee.value?.let { selectionnerCase(it) }
    }

    /** Affiche [r], avec la carte limitée à [combinaison] si le résultat la contient. */
    private fun publierResultat(r: ResultatExploration?, synthese: SyntheseExploration, combinaison: Int?) {
        val filtre = combinaison?.takeIf { c -> r?.scenarios?.any { it.combinaison == c } == true }
        _resultat.value = r
        _synthese.value = synthese
        _combinaisonFiltre.value = filtre
        _casesAffichees.value = if (r == null) emptyList() else casesPourCombinaison(r, filtre)
    }

    /** Retire le résultat affiché, qui n'est pas celui de la configuration ouverte. */
    private fun oublierResultat() {
        publierResultat(null, SyntheseExploration.VIDE, null)
        _parametresDuResultat.value = null
        _caseSelectionnee.value = null
        _scenarioSelectionne.value = null
    }

    fun selectionnerScenario(scenario: ScenarioExploration) {
        _scenarioSelectionne.value = scenario
    }

    /** Copies en mémoire uniquement : aucun animal, aucune consultation, aucune écriture en base. */
    fun ouvrirDansAnalyse(scenarios: List<ScenarioExploration>) {
        _rationsOuvertes.value = scenarios.map { it.copy(ration = copierRationExploration(it.ration)) }
    }

    fun fermerRations() {
        _rationsOuvertes.value = emptyList()
    }

    /** Remplace les aliments de la ration ouverte [id]. */
    fun modifierRationExploration(id: String, aliments: List<AlimentRation>) {
        _rationsOuvertes.update { scenarios ->
            scenarios.map { s ->
                if (s.id != id) s else s.copy(ration = s.ration.copy(alimentMutableList = aliments.toMutableList()))
            }
        }
    }

    /** Sauvegarde d'abord, puis publication atomique des résultats recalculés. */
    fun enregistrerCorrections() {
        if (_enregistrementCorrections.value) return
        val resultat = _resultat.value ?: return
        val p = _parametresDuResultat.value ?: return
        if (p != _parametres.value) {
            _erreur.value = translate("multiration.erreur.recalculerAvantCorrections")
            return
        }
        val editions = _rationsOuvertes.value
        if (editions.isEmpty()) return
        val signature = p.signature()
        val nouvelles = editions.map { s ->
            val lignes = s.ration.alimentMutableList.map {
                LigneCorrectionExploration(it.aliment?.uuid ?: it.refAlimUnif.orEmpty(), it.quantite)
            }
            CorrectionRationExploration(signature, cleScenarioExploration(s), lignes)
        }
        val cles = nouvelles.map { it.cleScenario }.toSet()
        val toutes = corrections.filterNot { it.configuration == signature && it.cleScenario in cles } + nouvelles
        _erreur.value = null
        _enregistrementCorrections.value = true
        lancer("multiration.erreur.corrections") {
            try {
                val (actualise, synthese) =
                        withContext(AppDispatchers.Default) { corriger(resultat, signature, nouvelles) }
                val courante = _explorationCourante.value
                val exploration = aEnregistrer(
                        uuid = courante?.uuid ?: genUUID(),
                        nom = courante?.nom ?: translate(
                            "multiration.explorationCorrigee", Clock.System.now().toString()
                        ),
                        p = p,
                        corrections = toutes
                )
                explorationRepository.saveExploration(exploration)
                corrections = toutes
                _explorationCourante.value = exploration
                publierResultat(actualise, synthese, _combinaisonFiltre.value)
                _caseSelectionnee.update { ancienne ->
                    ancienne?.let { a -> actualise.cases.firstOrNull { it.memeCellule(a) } }
                }
                _scenarioSelectionne.update { ancien -> actualise.scenarios.firstOrNull { it.id == ancien?.id } }
                _rationsOuvertes.value = emptyList()
                _message.value = translate("multiration.message.correctionsEnregistrees")
                lancer("multiration.erreur.lecture") { relireExplorations() }
            } finally {
                _enregistrementCorrections.value = false
            }
        }
    }

    private fun aEnregistrer(
            uuid: String,
            nom: String,
            p: ParametresExploration,
            corrections: List<CorrectionRationExploration>
    ) = ExplorationEnregistree(
            uuid = uuid,
            nom = nom,
            espece = p.espece.name,
            configurationJson = p.versJson().copy(corrections = corrections).versJson(),
            updatedAt = maintenantMs()
    )

    /** Aliment avec ses valeurs nutritionnelles, absentes de [aliments]. */
    suspend fun alimentComplet(id: String): AlimentEv? = foodRepository.getFoodsByUuids(listOf(id))[id]

    /** La table garde aussi les fabrications d'aliment complet, qui ont leur propre écran. */
    private suspend fun relireExplorations() {
        _explorations.value =
                explorationRepository.getAllExplorations().filterNot { FabricationJson.estFabrication(it) }
    }

    /**
     * Enregistre la configuration courante sous [nom]. Si une configuration enregistrée est en
     * cours d'édition et que [commeNouvelle] est faux, elle est mise à jour ; sinon une nouvelle
     * est créée.
     */
    fun enregistrerExploration(nom: String, commeNouvelle: Boolean = false) {
        val nomPropre = nom.trim()
        if (nomPropre.isEmpty()) {
            _erreur.value = translate("multiration.erreur.nomManquant")
            return
        }
        val courante = _explorationCourante.value?.takeIf { !commeNouvelle }
        val exploration = aEnregistrer(courante?.uuid ?: genUUID(), nomPropre, _parametres.value, corrections)
        lancer("commun.enregistrementImpossible") {
            explorationRepository.saveExploration(exploration)
            _explorationCourante.value = exploration
            _message.value = translate("multiration.message.enregistree", nomPropre)
            relireExplorations()
        }
    }

    /** Recharge une configuration : référentiels et aliments retrouvés par identifiant. */
    fun chargerExploration(uuid: String) {
        lancer("multiration.erreur.chargement") {
            val exploration = explorationRepository.getExplorationById(uuid) ?: return@lancer
            val json = ConfigurationExplorationJson.depuisJson(exploration.configurationJson)
            if (Espece.depuisCode(json.espece) == Espece.INCONNUE) {
                _erreur.value = translate("espece.inconnue.outil", json.espece)
                return@lancer
            }
            if (_references.value.isEmpty()) relireReferences()
            val aliments = foodRepository.getFoodsByUuids(json.listes.values.flatten().distinct())
            val (parametres, manquants) = json.versParametres(aliments, _references.value.map { it.uuid }.toSet())
            annulerCalcul()
            corrections = json.corrections
            _parametres.value = parametres
            oublierResultat()
            _explorationCourante.value = exploration
            val introuvables = manquants.takeIf { it.isNotEmpty() }
                    ?.let { " " + translate("multiration.message.introuvables", it.joinToString()) }
            _message.value = translate("multiration.message.chargee", exploration.nom) + introuvables.orEmpty()
            if (corrections.isNotEmpty() && manquants.isEmpty()) lancerCalcul()
        }
    }

    /** Supprime une configuration enregistrée ; ses paramètres restent à l'écran s'ils y sont. */
    fun supprimerExploration(uuid: String) {
        lancer("multiration.erreur.suppression") {
            explorationRepository.deleteExploration(uuid)
            if (_explorationCourante.value?.uuid == uuid) _explorationCourante.value = null
            relireExplorations()
        }
    }

    /** Repart d'une configuration vide (nouvelle exploration). */
    fun nouvelleExploration() {
        annulerCalcul()
        corrections = emptyList()
        fermerRations()
        _parametres.value = ParametresExploration(espece = _parametres.value.espece)
        oublierResultat()
        _explorationCourante.value = null
    }

    fun effacerMessage() {
        _message.value = null
    }

    /** CSV d'une ligne par ration calculée ; deux colonnes (aliment, quantité) par rôle employé. */
    fun csvScenarios(): String {
        val r = _resultat.value ?: return ""
        val roles = r.scenarios.flatMap { it.roles }.distinct()
        val entete =
                listOf(
                        "scenario", "combinaison", "referentiel", "poids_kg", "K", "besoin_standard_kcal",
                        "besoin_total_kcal", "energie_kcal", "ecart_energie_kcal", "statut", "composition"
                ) +
                        roles.map { it.name.lowercase() }.flatMap { listOf("aliment_$it", "quantite_${it}_g") } +
                        listOf("seuils_non_respectes", "seuils_non_renseignes", "message")
        val lignes =
                r.scenarios.map { s ->
                    listOf(
                            s.id, s.combinaison.toString(), s.reference.nom, nombreCsv(s.poids), nombreCsv(s.k),
                            nombreCsv(s.besoinStandard), nombreCsv(s.besoinTotal), nombreCsv(s.energie),
                            nombreCsv(s.ecartEnergie), s.statut.name, s.composition
                    ) +
                            roles.flatMap { role ->
                                val ligne = s.ration.alimentMutableList.getOrNull(s.roles.indexOf(role))
                                listOf(ligne?.aliment?.nom ?: "", nombreCsv(ligne?.quantite))
                            } +
                            listOf(
                                    s.seuilsManques.joinToString("; "),
                                    s.seuilsNonRenseignes.joinToString("; "),
                                    s.message
                            )
                }
        return csv(entete, lignes)
    }

    /** CSV d'une ligne par case de la carte (référentiel × poids × K). */
    fun csvCases(): String {
        val r = _resultat.value ?: return ""
        val entete = listOf(
                "referentiel", "poids_kg", "K", "zone", "combinaisons", "conformes", "sous_reserve",
                "min_seuils_manques", "seuils_limitants", "meilleur_scenario"
        )
        val lignes =
                r.cases.map { c ->
                    listOf(
                            c.reference.nom, nombreCsv(c.poids), nombreCsv(c.k), c.zone.name, c.combinaisons.toString(),
                            c.conformes.toString(), c.sousReserve.toString(), c.minSeuilsManques?.toString().orEmpty(),
                            c.seuilsLimitants, c.meilleurScenario?.id.orEmpty()
                    )
                }
        return csv(entete, lignes)
    }

    private fun nombreCsv(v: Double?): String = v?.let { nombreCourt(it) }.orEmpty()

    private fun csv(entete: List<String>, lignes: List<List<String>>): String =
            (listOf(entete) + lignes).joinToString("\n") { ligne -> ligne.joinToString(";") { Csv.champ(it) } }

    companion object {
        /** Nombre tapé avec un point ou une virgule ; NaN s'il n'est pas lisible. */
        fun nombre(texte: String): Double = texte.enNombre() ?: Double.NaN
    }
}
