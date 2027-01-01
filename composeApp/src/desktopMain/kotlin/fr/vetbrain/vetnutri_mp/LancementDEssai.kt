package fr.vetbrain.vetnutri_mp

import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Lancement fait par l'empaquetage, pas par un utilisateur : Java y note les classes chargées pour l'affichage et les
 * range dans une archive (`app.jsa`) livrée avec l'application, qui démarre alors deux fois plus vite.
 *
 * L'application s'ouvre sur un dossier personnel jetable (ni la base ni les réglages du poste ne sont lus ou écrits),
 * puis se ferme seule.
 */
internal object LancementDEssai {
    /** Posée par le plugin Compose, et par `compile_and_sign_macos.sh`. */
    val enCours: Boolean = System.getProperty("compose.aot.training-run") == "true"

    /** Laisse passer les travaux différés du démarrage : sauvegarde, contrôle de la base. */
    val DUREE = 12.seconds
    private val DUREE_MAXIMALE = 2.minutes

    /** À appeler avant toute lecture du dossier personnel. */
    fun preparer() {
        if (!enCours) return
        val dossier = Files.createTempDirectory("vetnutri-essai").toFile()
        System.setProperty("user.home", dossier.path)
        Runtime.getRuntime().addShutdownHook(thread(start = false) { dossier.deleteRecursively() })
        // Une application bloquée bloquerait l'empaquetage
        thread(isDaemon = true, name = "fin-du-lancement-d-essai") {
            Thread.sleep(DUREE_MAXIMALE.inWholeMilliseconds)
            System.err.println("Lancement d'essai interrompu : l'application ne s'est pas fermée")
            Runtime.getRuntime().halt(1)
        }
    }
}
