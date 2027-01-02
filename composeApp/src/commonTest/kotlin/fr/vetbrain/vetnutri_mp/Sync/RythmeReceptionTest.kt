package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Components.ActiviteUtilisateur
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Quand l'application redemande au serveur ce qui a été fait ailleurs. */
@OptIn(ExperimentalCoroutinesApi::class)
class RythmeReceptionTest {

    private val minute = 60_000L

    /** Attentes successives (minutes) après des passages (nouveauté reçue, autre poste actif). */
    private fun attentes(vararg passages: Pair<Boolean, Boolean?>): List<Long> {
        val rythme = RythmeReception()
        return passages.map { (recu, autre) ->
            rythme.passage(recu, autre, maintenant = 0L)
            rythme.prochaine.value / minute
        }
    }

    @Test
    fun seulDansLEspace_presqueRien() =
        assertEquals(listOf(10L, 10, 10), attentes(false to false, true to false, false to false))

    @Test
    fun aPlusieurs_deMoinsEnMoinsSouventPuisDeNouveauApresUneNouveaute() =
        assertEquals(
            listOf(1L, 2, 4, 5, 5, 1, 2),
            attentes(
                true to true, false to true, false to true, false to true, false to true, true to true, false to true
            )
        )

    @Test
    fun quelquUnArrivePuisPart() =
        assertEquals(listOf(10L, 1, 2, 10), attentes(false to false, false to true, false to true, false to false))

    @Test
    fun serveurQuiNeLeDitPas() =
        assertEquals(listOf(1L, 2, 4, 8, 10, 10, 1), attentes(
            true to null, false to null, false to null, false to null, false to null, false to null, true to null))

    @Test
    fun reseauCoupe_essaisDePlusEnPlusEspaces() {
        val rythme = RythmeReception()
        rythme.passage(recu = false, autrePosteActif = false, maintenant = 0L)
        val attentes = (1..6).map { rythme.echec(0L); rythme.prochaine.value / minute }
        assertEquals(listOf(1L, 2, 4, 8, 10, 10), attentes)
        rythme.passage(recu = false, autrePosteActif = false, maintenant = 0L)
        rythme.echec(0L)
        assertEquals(1L, rythme.prochaine.value / minute, "nouvelle panne : on recommence à une minute")
    }

    /** Un poste seul dans l'espace : chaque réception est un passage sans nouveauté. */
    private inner class Poste(private val portee: TestScope) {
        val rythme = RythmeReception()
        val activite = ActiviteUtilisateur()
        val recues = mutableListOf<Long>()
        var aEnvoyer = false
        var decalageHorloge = 0L
        fun heure() = portee.currentTime + decalageHorloge

        init {
            portee.backgroundScope.launch {
                receptionsRegulieres(rythme.prochaine, { aEnvoyer }, activite.attente(), {
                    recues += portee.currentTime / minute
                    rythme.passage(recu = false, autrePosteActif = false, maintenant = heure())
                }, ::heure)
            }
            portee.runCurrent()
        }

        fun avancer(minutes: Long) {
            portee.advanceTimeBy(minutes * minute)
            portee.runCurrent()
        }
    }

    @Test
    fun rienSansGeste_etAussitotAuRetour() = runTest {
        val poste = Poste(this)
        poste.avancer(60)
        assertEquals(emptyList(), poste.recues, "aucun passage encore : pas de compte, rien à demander")

        poste.rythme.passage(recu = false, autrePosteActif = false, maintenant = poste.heure())
        poste.activite.noter()
        poste.avancer(10)
        assertEquals(listOf(70L), poste.recues)
        poste.avancer(180)
        assertEquals(listOf(70L), poste.recues, "poste laissé allumé : plus aucune demande")
        poste.activite.noter()
        runCurrent()
        assertEquals(listOf(70L, 250L), poste.recues, "de retour devant l'écran : tout de suite")
    }

    /** Un geste compte pour chacun de ceux qui l'attendent (réceptions, annonces du site). */
    @Test
    fun unGesteVautPourTousCeuxQuiLAttendent() = runTest {
        val activite = ActiviteUtilisateur()
        val recus = mutableListOf<String>()
        for (nom in listOf("réceptions", "annonces")) backgroundScope.launch {
            val attendre = activite.attente()
            while (true) { attendre(); recus += nom }
        }
        runCurrent()
        assertEquals(emptyList(), recus)
        activite.noter()
        runCurrent()
        assertEquals(listOf("annonces", "réceptions"), recus.sorted())
        runCurrent()
        assertEquals(2, recus.size)
    }

    @Test
    fun ceQuiAttendDePartirNAttendPasDeGeste() = runTest {
        val poste = Poste(this)
        poste.rythme.echec(poste.heure())
        poste.aEnvoyer = true
        poste.avancer(1)
        assertEquals(listOf(1L), poste.recues)
    }

    /** L'ouverture d'une fiche, un envoi… ont déjà tout reçu : la demande régulière est repoussée d'autant. */
    @Test
    fun unAutrePassageRepousseLaDemande() = runTest {
        val poste = Poste(this)
        poste.rythme.passage(recu = false, autrePosteActif = false, maintenant = poste.heure())
        poste.activite.noter()
        poste.avancer(9)
        poste.rythme.passage(recu = false, autrePosteActif = false, maintenant = poste.heure())
        poste.avancer(9)
        assertEquals(emptyList(), poste.recues)
        poste.avancer(1)
        assertEquals(listOf(19L), poste.recues)
    }

    @Test
    fun veilleEtHorlogeReculee() = runTest {
        val poste = Poste(this)
        poste.rythme.passage(recu = false, autrePosteActif = false, maintenant = poste.heure())
        poste.activite.noter()
        poste.decalageHorloge = 8 * 60 * minute
        poste.avancer(1)
        assertEquals(1, poste.recues.size, "l'ordinateur a dormi huit heures : l'heure est passée")

        poste.activite.noter()
        poste.decalageHorloge = -24 * 60 * minute
        poste.avancer(1)
        assertEquals(2, poste.recues.size, "horloge reculée d'un jour : les demandes ne s'arrêtent pas pour un jour")
    }
}
