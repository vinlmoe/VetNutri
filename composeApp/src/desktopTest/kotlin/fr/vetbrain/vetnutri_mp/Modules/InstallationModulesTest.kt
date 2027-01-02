package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Utils.familleDuPaquet
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Compléments de Word et de PowerPoint fabriqués par le logiciel, et leur installation. */
class InstallationModulesTest : SocleModules("installation") {
    private fun contenu(archive: ByteArray): Map<String, ByteArray> =
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
        }

    /** Inverse de [compresserVba]. */
    private fun decompresser(x: ByteArray): ByteArray {
        val sortie = ByteArrayOutputStream()
        fun u16(i: Int) = (x[i].toInt() and 0xFF) or (x[i + 1].toInt() and 0xFF shl 8)
        assertEquals(1, x[0])
        var i = 1
        while (i < x.size) {
            val entete = u16(i)
            assertEquals(0xB, entete ushr 12)
            val fin = i + (entete and 0xFFF) + 3
            i += 2
            var bloc = ByteArray(0)
            while (i < fin) {
                val drapeaux = x[i++].toInt()
                for (rang in 0 until 8) {
                    if (i >= fin) break
                    if (drapeaux ushr rang and 1 == 0) bloc += x[i++] else {
                        var bits = 4
                        while (1 shl bits < bloc.size) bits++
                        val jeton = u16(i)
                        i += 2
                        val distance = (jeton ushr (16 - bits)) + 1
                        repeat((jeton and (0xFFFF ushr bits)) + 3) { bloc += bloc[bloc.size - distance] }
                    }
                }
            }
            sortie.write(bloc)
        }
        return sortie.toByteArray()
    }

    /** Construite sous Windows, l'application y trouve des « \r\n » et ne séparait plus les parties d'un module. */
    @Test
    fun lesFinsDeLigneDeWindowsNeChangentRien() {
        assertEquals("titre\n\nSub A()\n", texteDeRessource("titre\r\n\r\nSub A()\r\n".toByteArray()))
    }

    @Test
    fun laCompressionVbaSeRelit() {
        val textes = listOf(
            "a", "a".repeat(26), "#aaabcdefaaaaghijaaaaaklaaamnopqaaaaaaaaaaaarstuvwxyzaaa", ModuleOffice.WORD.macros(),
            "x".repeat(9000)
        )
        textes.forEach { assertContentEquals(it.toByteArray(), decompresser(compresserVba(it.toByteArray()))) }
        // Exemple de la spécification [MS-OVBA], 3.2.3 : 73 fois la même lettre
        val exemple = compresserVba("a".repeat(73).toByteArray())
        assertEquals("0103B002614500", exemple.joinToString("") { "%02X".format(it) })
    }

    @Test
    fun lesMacrosSontCompletesDansChaqueLangue() {
        val page = charset("windows-1252")
        val debut = Regex("(?m)^(Public|Private) (Sub|Function) ")
        val fin = Regex("(?m)^End (Sub|Function)")
        listOf("fr", "en", "zh").forEach { langue ->
            LocalizationManager.initialize(langue)
            ModuleOffice.entries.forEach { module ->
                val macros = module.macros()
                assertFalse("{{" in macros || "@MODULE@" in macros || "@DESCRIPTION@" in macros)
                assertTrue("IRibbonControl" in macros)
                // L'éditeur Visual Basic lit la page de code 1252, et refuse les lignes trop longues
                assertEquals(macros, String(macros.toByteArray(page), page))
                assertTrue(macros.lines().all { it.length < 1000 })
                // Chaque ligne se termine comme Windows l'attend
                assertEquals(macros.count { it == '\n' }, macros.count { it == '\r' })
                assertEquals(debut.findAll(macros).count(), fin.findAll(macros).count())
                val instructions = macros.lines().filterNot { it.trimStart().startsWith("'") }
                if (langue == "en") assertTrue(instructions.none { "l'animal" in it })
            }
        }
    }

    @Test
    fun lesComplementsSontDesFichiersOfficeComplets() {
        val relation = Regex("Target=\"([^\"]+)\"")
        val bouton = Regex("onAction=\"([^\"]+)\"")
        val lecteurXml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        ModuleOffice.entries.forEach { module ->
            val octets = module.complement()
            assertContentEquals(octets, module.complement(), "Le même complément à chaque fois")
            val parties = contenu(octets)
            parties.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }
                .forEach { (_, xml) -> lecteurXml.parse(ByteArrayInputStream(xml)) }
            // Chaque cible d'une relation existe
            parties.filterKeys { it.endsWith(".rels") }.forEach { (nom, xml) ->
                val base = File("/" + nom.substringBefore("_rels/"))
                relation.findAll(xml.decodeToString()).map { it.groupValues[1] }.forEach { cible ->
                    assertTrue(File(base, cible).normalize().path.drop(1) in parties, "$nom -> $cible")
                }
            }
            val ruban = parties.getValue("customUI/customUI.xml").decodeToString()
            val macros = module.macros()
            val actions = bouton.findAll(ruban).map { it.groupValues[1] }.toList()
            assertEquals(3, actions.size)
            actions.forEach { assertTrue("Public Sub $it(" in macros, it) }
            File(dossier, module.fichier).writeBytes(octets)
        }
    }

    /** Application du Microsoft Store : le dossier de PowerPoint, absent, naît à part, invisible d'Office. */
    @Test
    fun dossierAbsentPourLApplicationDuStore() {
        val reglages = File(dossier, "Roaming")
        val prives = File(dossier, "Local/Packages/VetNutri_abc/LocalCache/Roaming")
        val installation = InstallationModules(Poste.WINDOWS, dossier, reglages, prives) { null }
        val visible = File(reglages, "Microsoft/AddIns")
        // Ce que Windows montre à l'application : le dossier privé, à la place du vrai
        val invisible = File(prives, "Microsoft/AddIns").apply { mkdirs() }
        visible.parentFile.mkdirs()
        Files.createSymbolicLink(visible.toPath(), invisible.toPath())

        val erreur = assertFailsWith<ErreurModule> { installation.installer(ModuleOffice.POWERPOINT) }
        assertTrue(visible.path in erreur.message.orEmpty())
        assertFalse(installation.installe(ModuleOffice.POWERPOINT), "Pas annoncé comme installé")
        assertEquals(listOf(prives), prives.walk().toList(), "Rien ne reste à part")

        Files.delete(visible.toPath())
        visible.mkdirs()
        assertEquals(File(visible, "VetNutri.ppam"), installation.installer(ModuleOffice.POWERPOINT))
        assertTrue(installation.installe(ModuleOffice.POWERPOINT))
    }

    @Test
    fun applicationVenueDuStore() {
        val store = "C:\\Program Files\\WindowsApps\\VetBrain.VetNutriMP_3.4.4.0_x64__8wekyb3d8bbwe\\VetNutriMP.exe"
        assertEquals("VetBrain.VetNutriMP_8wekyb3d8bbwe", familleDuPaquet(store))
        assertNull(familleDuPaquet("C:\\Program Files\\VetNutriMP\\VetNutriMP.exe"))
        assertNull(familleDuPaquet(null))
    }

    @Test
    fun installerSousWindows() {
        val reglages = File(dossier, "Roaming")
        var choisi: File? = null
        val installation = InstallationModules(Poste.WINDOWS, dossier, reglages) { choisi }
        assertFalse(installation.installe(ModuleOffice.WORD))
        installation.mettreAJour()
        assertFalse(reglages.exists(), "Rien n'est posé sans qu'on l'ait demandé")
        assertEquals(File(reglages, "Microsoft/Word/STARTUP/VetNutri.dotm"), installation.installer(ModuleOffice.WORD))
        assertEquals(File(reglages, "Microsoft/AddIns/VetNutri.ppam"), installation.installer(ModuleOffice.POWERPOINT))
        assertTrue(installation.installe(ModuleOffice.WORD))

        val word = File(reglages, "Microsoft/Word/STARTUP/VetNutri.dotm")
        word.setLastModified(1_000_000_000_000)
        installation.mettreAJour()
        assertEquals(1_000_000_000_000, word.lastModified(), "À jour : pas réécrit")
        LocalizationManager.initialize("en")
        installation.mettreAJour()
        assertContentEquals(ModuleOffice.WORD.complement(), word.readBytes())

        installation.retirer(ModuleOffice.WORD)
        assertFalse(word.exists())
        assertTrue(installation.installe(ModuleOffice.POWERPOINT))
        choisi = File(dossier, "Modèles").apply { mkdirs() }
        assertEquals(File(choisi, "VetNutri.dotm"), installation.installer(ModuleOffice.WORD))
    }

    /** Dossier de démarrage de Word, lu dans le registre : accents selon la console, variables, dossier disparu. */
    @Test
    fun dossierDeDemarrageDuRegistre() {
        val choisi = File(dossier, "Zoé/Démarrage").apply { mkdirs() }
        fun lire(chemin: String, page: String): File? {
            val reponse = "\r\nHKEY_CURRENT_USER\\Software\\Microsoft\\Office\\16.0\\Word\\Options\r\n" +
                "    STARTUP-PATH    REG_EXPAND_SZ    $chemin\r\n\r\n"
            return InstallationModules.dossierLu(reponse.toByteArray(charset(page))) {
                if (it == "ICI") dossier.path else null
            }
        }
        for (page in listOf("UTF-8", "IBM850", "windows-1252", "IBM437")) {
            assertTrue(lire(choisi.path, page)?.isDirectory == true, page)
        }
        assertTrue(lire("%ICI%/Zoé/Démarrage", "IBM850")?.isDirectory == true)
        assertNull(lire("%INCONNUE%/Zoé", "UTF-8"))
        assertNull(lire(File(dossier, "disparu").path, "UTF-8"))
        assertNull(InstallationModules.dossierLu("ERREUR : clé introuvable".toByteArray()) { null })
    }

    /** Un fichier posé abîmé, ou un dossier à sa place : remplacé, ou refusé avec une explication. */
    @Test
    fun installerParDessusUnFichierAbime() {
        val reglages = File(dossier, "Roaming")
        val installation = InstallationModules(Poste.WINDOWS, dossier, reglages) { null }
        val word = installation.installer(ModuleOffice.WORD)
        word.writeBytes(word.readBytes().copyOf(1000))
        installation.mettreAJour()
        assertContentEquals(ModuleOffice.WORD.complement(), word.readBytes())
        File(reglages, "Microsoft/AddIns/VetNutri.ppam/dedans").mkdirs()
        assertFalse(installation.installe(ModuleOffice.POWERPOINT))
        val refus = assertFailsWith<ErreurModule> { installation.installer(ModuleOffice.POWERPOINT) }
        assertTrue(refus.message.orEmpty().isNotBlank())
        assertFailsWith<ErreurModule> { installation.retirer(ModuleOffice.POWERPOINT) }
    }

    @Test
    fun installerSurMac() {
        val installation = InstallationModules(Poste.MAC, dossier, File(dossier, "sans objet")) { null }
        ModuleOffice.entries.forEach { installation.installer(it) }
        val groupe = File(dossier, "Library/Group Containers/UBF8T346G9.Office/User Content.localized")
        assertTrue(File(groupe, "Startup.localized/Word/VetNutri.dotm").isFile)
        assertTrue(File(groupe, "Add-Ins.localized/VetNutri.ppam").isFile)
        val scripts = listOf("com.microsoft.Word", "com.microsoft.Powerpoint")
            .map { File(dossier, "Library/Application Scripts/$it/VetNutri.applescript") }
        assertTrue(scripts.all { it.isFile })
        assertTrue(scripts.first().readText().all { it.code < 127 })
        installation.retirer(ModuleOffice.WORD)
        assertEquals(listOf(false, true), scripts.map { it.isFile })
    }

    @Test
    fun ailleursIlResteLesFichiersEtLatex() {
        val installation = InstallationModules(Poste.AUTRE, dossier, dossier) { null }
        assertFalse(installation.disponible)
        assertNull(installation.fichier(ModuleOffice.WORD))
        assertFailsWith<ErreurModule> { installation.installer(ModuleOffice.WORD) }
        val fichiers = InstallationModules.enregistrerDans(File(dossier, "a-distribuer"))
        val noms = listOf("VetNutri.dotm", "VetNutri.ppam", "vetnutri.sty", "VetNutri.applescript", "LISEZMOI.txt")
        assertEquals(noms, fichiers.map { it.name })
        assertTrue(fichiers.all { it.length() > 500 })
    }
}
