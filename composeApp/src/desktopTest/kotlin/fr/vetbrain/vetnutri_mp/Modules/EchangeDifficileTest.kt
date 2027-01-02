package fr.vetbrain.vetnutri_mp.Modules

import java.io.File
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** L'échange avec les documents quand tout va mal : demandes simultanées, fichiers abîmés, dossier vidé. */
class EchangeDifficileTest : SocleModules("difficile") {
    private val echange = File(dossier, "modules")
    private val macro = Macro(echange)

    private fun logiciel() = LienDocuments(echange) { BaseDocuments.base }

    /** Soixante demandes déposées ensemble, deux logiciels ouverts sur le dossier : une réponse chacune, la bonne. */
    @Test
    fun soixanteDemandesEnMemeTemps() = macro.logicielOuvert(logiciel(), logiciel()) {
        val fiches = listOf(
            "Rex" to "ex-rex\tex-rex-c1", "Rex" to "ex-rex\tex-rex-c2", "Mina" to "ex-mina\tex-mina-c2",
            "Pixel" to "ex-pixel\tex-pixel-c1"
        )
        val besoins = fiches.mapIndexed { i, (_, fiche) ->
            macro.actualiser("9$i", "dossier=aaaa\t$fiche\t", "element=aaaa\tvaleur\tbesoin").last()[4]
        }
        val figures = listOf("poids", "couverture", "origine")
        (100..159).map { n ->
            async {
                val (nom, fiche) = fiches[n % 4]
                val r = macro.actualiser(
                    "$n", "dossier=aaaa\t$fiche\t", "element=aaaa\tvaleur\tanimal", "element=aaaa\tvaleur\tbesoin",
                    "element=aaaa\tfigure\t${figures[n % 3]}"
                )
                assertEquals(listOf("OK", "dossier", "valeur", "valeur", "figure"), r.map { it[0] })
                assertEquals(nom to besoins[n % 4], r[2][4] to r[3][4])
                assertEquals("$n-figure1.png", r[4][4])
                // Rien n'est rendu : soixante images gardées jusqu'à la fin rempliraient la mémoire
                assertTrue(ImageIO.read(File(echange, r[4][4])).width > 500, "$n")
            }
        }.awaitAll()
        val restes = echange.list().orEmpty()
            .filter { it.endsWith(ProtocoleOffice.DEMANDE) || it.endsWith(".nouveau") }
        assertEquals(emptyList(), restes)
    }

    /** Un manque de mémoire pendant une demande : elle reçoit une erreur, Word et LaTeX gardent leur lien. */
    @Test
    fun uneErreurGraveNeCoupePasLeLien() {
        var pannes = 0
        val lien = LienDocuments(echange) { if (pannes-- > 0) throw OutOfMemoryError("essai") else BaseDocuments.base }
        macro.logicielOuvert(lien) {
            pannes = 1
            assertEquals(ProtocoleOffice.ERREUR, macro.actualiser("1", *NOM_DE_REX)[0][0])
            assertEquals(listOf("OK", "dossier", "valeur"), macro.actualiser("2", *NOM_DE_REX).map { it[0] })

            val tex = documentTex("\\usepackage{vetnutri}")
            lien.latex.relier(tex, "")
            pannes = 1
            for (n in 1..2) demanderLatex(tex, n, "Rex")
            assertTrue("\\vnassocier{Rex}" in File(tex.parentFile, "vetnutri/index.tex").readText())
        }
    }

    /** N'importe quoi dans le fichier d'une demande : une erreur en réponse, et le logiciel répond encore après. */
    @Test
    fun lesDemandesAbimeesSontRefusees() = macro.logicielOuvert(logiciel()) {
        val coupee = ProtocoleOffice.coder("module=word\r\naction=actualiser").take(20)
        val abimees = listOf(
            "", "\n\n\n", "=", "action", "action=\\u00", "action=choisir\\uZZZZ", coupee,
            "action=supprimer\ndossier=\t\t\t\t\t"
        ).map { it.toByteArray() } + Random(7).nextBytes(5000)
        abimees.forEachIndexed { i, octets -> macro.deposer("$i", octets) }
        abimees.indices.forEach { i ->
            val r = macro.reponse("$i")
            assertEquals(ProtocoleOffice.ERREUR, r[0][0], "$i")
            assertTrue(r[1][0].length > 10, "$i : le document dit pourquoi")
        }
        // Lignes incomplètes, inconnues, ou noms absurdes : le reste du document se met à jour
        val r = macro.actualiser(
            "50", "dossier=aaaa\tex-rex", "dossier=", "element=", "element=aaaa", "element=aaaa\tvaleur",
            "element=aaaa\tdessin\tpoids", "element=aaaa\tfigure\t../../../tmp/x",
            "element=aaaa\tfigure\tevolution.../x", "element=aaaa\ttableau\t",
            "element=aaaa\tfigure\tpoids.cone,0,5-2", "element=aaaa\tvaleur\t${"x".repeat(50_000)}",
            "element=groupes\tfigure\tgroupes", "element=aaaa\tvaleur\tanimal", "n'importe=quoi"
        )
        assertEquals("OK", r[0][0])
        assertEquals(listOf("valeur", "aaaa", "animal", "Nom de l'animal", "Rex"), r.last { it[0] == "valeur" })
        // Un dossier à la place d'un fichier
        File(echange, "51${ProtocoleOffice.DEMANDE}").mkdirs()
        assertEquals(ProtocoleOffice.ERREUR, macro.reponse("51")[0][0])
        assertEquals("OK", macro.actualiser("52", *NOM_DE_REX)[0][0])
    }

    /** Un document de mille champs : une seule lecture de la base, réponse en quelques secondes. */
    @Test
    fun unTresLongDocument() = macro.logicielOuvert(logiciel()) {
        val noms = SourceBureau(BaseDocuments.base).dossier("ex-rex", "ex-rex-c1").valeurs().map { it.cle }
        val demandes = (0 until 1000).map { "element=aaaa\tvaleur\t${noms[it % noms.size]}" }.distinct()
        val r = withTimeout(15_000) {
            macro.actualiser("1", "dossier=aaaa\tex-rex\tex-rex-c1\t", *demandes.toTypedArray())
        }
        assertEquals(demandes.size, r.count { it[0] == "valeur" })
    }

    @Test
    fun leDossierVideSeRefaitEtUnSecondLogicielPrendLeRelais() = runBlocking(Dispatchers.Default) {
        val premier = launch { logiciel().surveiller() }
        macro.attendreOuvert()
        assertTrue(echange.deleteRecursively())
        macro.attendreOuvert()
        val second = launch { logiciel().surveiller() }
        // Le second ne se voit de nulle part tant que le premier est ouvert : le temps qu'il démarre
        delay(500)
        premier.cancelAndJoin()
        macro.attendreOuvert()
        assertEquals("OK", withTimeout(10_000) { macro.actualiser("1", *NOM_DE_REX) }[0][0])
        second.cancelAndJoin()
        assertFalse(File(echange, ProtocoleOffice.OUVERT).exists())
    }

    /** Comparaisons et analyses illisibles : rien n'est écrasé, le message nomme le fichier, le reste fonctionne. */
    @Test
    fun unFichierDeComparaisonsAbimeNestPasEcrase() {
        echange.mkdirs()
        val lien = logiciel()
        val comparaisons = lien.enregistres.comparaisons
        val rations = listOf("ex-rex-c1-r1", "ex-rex-c1-r2", "ration-supprimee")
        val bonne = Comparaison("essai", "Essai", listOf(GroupeRations("Toutes", rations)))
        comparaisons.enregistrer(bonne)
        val fichier = File(echange, "comparaisons.json")
        val texte = fichier.readText()
        for (abime in listOf("", "{", texte.dropLast(5), "[{}]", "null", "[1]", "\u0000\u0000")) {
            fichier.writeText(abime)
            val erreur = assertFailsWith<ErreurModule>(abime) { comparaisons.lire() }
            assertTrue("comparaisons.json" in erreur.message.orEmpty(), abime)
            assertFailsWith<ErreurModule>(abime) { comparaisons.enregistrer(bonne) }
            assertEquals(abime, fichier.readText())
        }
        macro.logicielOuvert(lien) {
            val sansGroupes = macro.actualiser("1", "element=groupes\tfigure\tgroupes.essai.energie", *NOM_DE_REX)
            assertEquals(listOf("OK", "perdu", "dossier", "valeur"), sansGroupes.map { it[0] })
            // Écrit par une version plus récente : ce qui est inconnu est ignoré
            fichier.writeText(texte.replaceFirst("{", "{ \"nouveau\": [1, 2],"))
            val r = macro.actualiser(
                "2", "element=groupes\tfigure\tgroupes.essai.energie",
                "element=groupes\ttableau\tgroupes.essai.energie", "element=groupes\tfigure\tgroupes.essai.rien"
            )
            assertEquals(listOf("OK", "figure", "tableau", "perdu"), r.map { it[0] })
        }
        File(echange, "documents-latex.json").writeText("[\"abime")
        assertEquals(emptyList(), logiciel().latex.documents.liste.value)
    }

    /** Un document LaTeX demande n'importe quoi : l'erreur s'y lit, et rien ne s'écrit hors de son dossier. */
    @Test
    fun unDocumentLatexNecritQueDansSonDossier() {
        val lien = logiciel()
        macro.logicielOuvert(lien) {
            val tex = documentTex("\\vnanimal{Rex}")
            lien.latex.relier(tex, "")
            val vetnutri = File(tex.parentFile, "vetnutri")
            fun dehors() = dossier.walk()
                .filter { it.isFile && !it.startsWith(vetnutri) && !it.startsWith(echange) }.map { it.name }.toSet()
            val avant = dehors()
            var n = 0
            suspend fun demander(animal: String, objet: String = ""): String? {
                demanderLatex(tex, ++n, animal, objet)
                return File(vetnutri, "erreur.tex").takeIf { it.exists() }?.readText()
            }
            for (nom in listOf(
                "../../../dehors", "evolution.../../../dehors", "couverture.../../dehors",
                "groupes.../../dehors.energie", "analyse.../../../dehors.barres", "poids.../../dehors",
                "ration1./../../dehors", "..", "/tmp/dehors", "a\\b{c}%#"
            )) {
                assertNotNull(demander("Rex", "figure=$nom"), nom)
                if (ContenuLibre.est(nom)) assertNotNull(demander("Rex", "tableau=$nom"), nom)
            }
            assertNotNull(demander("../../dehors"))
            assertEquals(avant, dehors())
            assertEquals(emptyList(), vetnutri.walk().filter { "dehors" in it.name }.toList())
            // Un fichier à moitié écrit attend sa fin : laisse au logiciel le temps de le lire quelques fois
            val demande = File(tex.parentFile, "vetnutri-demande.txt")
            demande.writeText("demande=${n + 1}\nanimal=Rex\nconsul")
            delay(600)
            assertTrue(demande.exists())
            assertEquals("$n", File(vetnutri, "reponse.txt").readText().trim())
            assertNull(demander("Rex", "figure=origine"))
            assertTrue(vetnutri.walk().any { it.name == "origine.pdf" && it.length() > 500 })
        }
    }

    private fun documentTex(texte: String) =
        File(dossier, "a/b/rapport.tex").apply { parentFile.mkdirs(); writeText(texte) }

    private companion object {
        /** La plus simple des demandes : le nom de l'animal, à sa dernière consultation. */
        val NOM_DE_REX = arrayOf("dossier=aaaa\tex-rex\t\t", "element=aaaa\tvaleur\tanimal")
    }
}
