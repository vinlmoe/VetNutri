package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.getDatabasePath
import fr.vetbrain.vetnutri_mp.DataBase.restreindreAuCompte
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.remplacerFichier
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Base ouverte, relue seulement si elle a changé, une demande à la fois : un document en fait souvent plusieurs. */
internal class BasePartagee(private val base: () -> AppDatabase) {
    private val lecture = Mutex()
    private var derniere: Triple<AppDatabase, String, SourceModules>? = null

    suspend fun <T> lire(faire: suspend (SourceModules) -> T): T = lecture.withLock { faire(source()) }

    private suspend fun source(): SourceModules {
        val b = base()
        val neuve = SourceBureau(b)
        val etat = neuve.etat() ?: return neuve
        derniere?.let { (deja, avant, s) -> if (deja === b && avant == etat) return s }
        return neuve.also { derniere = Triple(b, etat, it) }
    }
}

/**
 * Lien entre le logiciel ouvert et les documents. Les macros et vetnutri.sty déposent un fichier de demande, le
 * logiciel répond à côté : ni port réseau, ni programme à lancer. [dossier] n'est lisible que du compte du poste.
 */
internal class LienDocuments(private val dossier: File, private val base: () -> AppDatabase) {
    val enregistres = Enregistres(
        CarnetFichier(File(dossier, "comparaisons.json")), CarnetFichier(File(dossier, "analyses-aliments.json"))
    )
    private val basePartagee = BasePartagee(base)
    val latex = LienLatex(File(dossier, "documents-latex.json"), enregistres, basePartagee)

    private val _fenetre = MutableStateFlow<DemandeChoix?>(null)

    /** Fenêtre de choix à montrer. */
    val fenetre: StateFlow<DemandeChoix?> = _fenetre.asStateFlow()

    private val uneFenetre = Mutex()
    private val enCours: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun nouvelleSource(): SourceModules = SourceBureau(base())

    /** Montre la fenêtre et attend le choix ; la demande d'un document remplace la fenêtre ouverte sans document. */
    suspend fun choisir(demande: DemandeChoix): Choix? {
        _fenetre.value?.takeIf { it.mode == ModeChoix.LIBRE }?.reponse?.complete(null)
        return uneFenetre.withLock {
            _fenetre.value = demande
            try {
                demande.reponse.await()
            } finally {
                _fenetre.value = null
            }
        }
    }

    /** Répond aux demandes jusqu'à l'annulation de la coroutine. */
    suspend fun surveiller(): Unit = withContext(AppDispatchers.IO) {
        try {
            dossier.mkdirs()
            restreindreAuCompte(dossier)
            System.getProperty("jpackage.app-path")?.let {
                File(dossier, ProtocoleOffice.PROGRAMME).writeText(ProtocoleOffice.coder(it))
            }
            annoncer()
        } catch (e: IOException) {
            AppLog.w(TAG, "Dossier d'échange indisponible : ${e.message}")
            return@withContext
        }
        try {
            coroutineScope {
                var tour = 0
                var rapides = 0
                while (true) {
                    if (tour % TOURS_MENAGE == 0) retirerAnciens()
                    if (tour % TOURS_ANNONCE == 0) annoncer()
                    releverOffice(this)
                    // Une compilation fait ses demandes l'une après l'autre : la suivante arrive aussitôt
                    if (latex.relever(relister = tour % TOURS_RELISTER == 0)) rapides = TOURS_RAPIDES
                    else if (rapides > 0) rapides--
                    tour++
                    delay(if (rapides > 0) PERIODE_RAPIDE else PERIODE)
                }
            }
        } finally {
            File(dossier, ProtocoleOffice.OUVERT).delete()
        }
    }

    /** Dit que le logiciel est ouvert ; à redire si le dossier a été vidé, ou si un autre exemplaire s'est fermé. */
    private fun annoncer() {
        val ouvert = File(dossier, ProtocoleOffice.OUVERT)
        if (ouvert.exists()) return
        try {
            if (dossier.mkdirs()) restreindreAuCompte(dossier)
            ouvert.writeText("oui")
        } catch (e: IOException) {
            AppLog.d(TAG, "Dossier d'échange : ${e.message}")
        }
    }

    private fun releverOffice(scope: CoroutineScope) {
        dossier.listFiles { f -> f.name.endsWith(ProtocoleOffice.DEMANDE) }?.forEach { f ->
            val numero = f.name.removeSuffix(ProtocoleOffice.DEMANDE)
            val recu = File(dossier, numero + ProtocoleOffice.RECU)
            // Renommer vaut accusé de réception, et un seul logiciel ouvert y réussit
            try {
                Files.move(f.toPath(), recu.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (e: IOException) {
                AppLog.d(TAG, "Demande déjà prise : ${e.message}")
                return@forEach
            }
            enCours += numero
            scope.launch { repondre(numero, recu) }
        }
    }

    /** Retire les fichiers oubliés (document fermé pendant une demande) : ils contiennent des données de patients. */
    private fun retirerAnciens() {
        val maintenant = System.currentTimeMillis()
        dossier.listFiles { f -> ProtocoleOffice.estUnEchange(f.name) }?.forEach { f ->
            val permis = if (f.name.endsWith(ProtocoleOffice.DEMANDE)) AGE_DEMANDE_MS else AGE_ECHANGE_MS
            val numero = f.name.substringBefore('-').substringBefore('.')
            if (numero !in enCours && maintenant - f.lastModified() > permis) f.delete()
        }
    }

    private suspend fun repondre(numero: String, recu: File) {
        var reponse = listOf(ProtocoleOffice.ANNULE)
        try {
            val demande = DemandeOffice(ProtocoleOffice.decoder(recu.readText()))
            val abandonnee = File(dossier, numero + ProtocoleOffice.ABANDON)
            val lignes = coroutineScope {
                val travail = async { traiter(demande, numero) }
                val abandon = async { while (!abandonnee.exists()) delay(PERIODE) }
                select {
                    travail.onAwait { it }
                    abandon.onAwait { null }
                }.also { travail.cancel(); abandon.cancel() }
            }
            if (lignes != null) reponse = listOf(ProtocoleOffice.OK) + lignes
        } catch (e: ErreurModule) {
            reponse = listOf(ProtocoleOffice.ERREUR, e.message.orEmpty())
        } catch (e: Throwable) {
            // Aussi un manque de mémoire : une demande qui échoue ne coupe pas le lien des autres documents
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Demande d'un document : ${e.message}", e)
            reponse = listOf(ProtocoleOffice.ERREUR, translate("documents.erreur.interne"))
        } finally {
            // Aussi quand le logiciel se ferme : le document n'attend pas pour rien
            deposer(numero, reponse)
            enCours -= numero
        }
    }

    private fun deposer(numero: String, reponse: List<String>) {
        val provisoire = File(dossier, numero + ProtocoleOffice.NOUVEAU)
        try {
            remplacerFichier(File(dossier, numero + ProtocoleOffice.REPONSE), provisoire) {
                it.writeText(ProtocoleOffice.coder(reponse.joinToString("\n")))
            }
        } catch (e: IOException) {
            AppLog.w(TAG, "Réponse non écrite : ${e.message}")
        }
    }

    /** Lignes de la réponse ; null si l'utilisateur renonce. */
    private suspend fun traiter(d: DemandeOffice, numero: String): List<String>? = when (d.action) {
        "choisir" -> inserer(d, numero)
        "animal" -> changerAnimal(d, numero)
        "actualiser" -> calculer(numero) { actualiser(d.documents, d.elements) }
        else -> throw ErreurModule(translate("documents.erreur.demandeInconnue"))
    }

    private suspend fun <T> calculer(numero: String, faire: suspend ReponseOffice.() -> T): T =
        basePartagee.lire { source -> ReponseOffice(source, enregistres, dossier, numero).faire() }

    private suspend fun inserer(d: DemandeOffice, numero: String): List<String>? {
        val courant = d.documents.firstOrNull { it.code == d.courant }
        val mode = if (d.module == ModuleOffice.POWERPOINT.source) ModeChoix.POWERPOINT else ModeChoix.WORD
        val choix = choisir(DemandeChoix(mode, courant?.animal, courant?.consultation, d.documents)) ?: return null
        return calculer(numero) { inserer(choix, d.documents) }
    }

    private suspend fun changerAnimal(d: DemandeOffice, numero: String): List<String>? {
        if (d.documents.isEmpty()) throw ErreurModule(translate("documents.erreur.sansAnimal"))
        val courant = d.documents.firstOrNull { it.code == d.courant } ?: d.documents.first()
        val ranges = listOf(courant) + (d.documents - courant)
        val choix = choisir(DemandeChoix(ModeChoix.ANIMAL, courant.animal, courant.consultation, ranges))
        if (choix !is Choix.Animal) return null
        val documents = d.documents.map {
            if (it.code == choix.remplace) it.copy(animal = choix.animal, consultation = choix.consultation) else it
        }
        return listOf(ProtocoleOffice.ligne("courant", choix.remplace)) +
            calculer(numero) { actualiser(documents, d.elements) }
    }

    companion object {
        private const val TAG = "Modules"

        /** Attente entre deux tours de surveillance (ms), et pendant une compilation LaTeX. */
        private const val PERIODE = 250L
        private const val PERIODE_RAPIDE = 20L

        /** Nombre de tours entre deux passages : ménage (une minute), annonce, recherche de sous-dossiers LaTeX. */
        private const val TOURS_MENAGE = 240
        private const val TOURS_ANNONCE = 8
        private const val TOURS_RELISTER = 10
        private const val TOURS_RAPIDES = 50

        /** Âge auquel une demande sans réponse, ou tout autre fichier d'échange, est oublié (ms). */
        private const val AGE_DEMANDE_MS = 120_000L
        private const val AGE_ECHANGE_MS = 900_000L

        /** À côté des données de l'application. */
        fun dossierParDefaut(): File = File(File(getDatabasePath()).parentFile.absoluteFile.parentFile, "modules")
    }
}
