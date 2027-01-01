package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Service.MemoireDeSauvegarde
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM

/** Taille et date de [fichier], que toute écriture change ; null s'il manque. */
private fun etatDuFichier(fichier: Path): String? = FileSystem.SYSTEM.metadataOrNull(fichier)?.let { m ->
    m.lastModifiedAtMillis?.let { "${m.size}@$it" }
}

/**
 * Retient, dans `<base>.<suffixe>`, l'état de la base [dbPath] au moment d'une copie : tant que la base n'a pas
 * changé, la copie n'est pas à refaire au lancement suivant.
 *
 * L'état est celui des fichiers (taille et date de la base et de son WAL), donc aucune écriture ne lui échappe, même
 * faite par un autre programme. Au moindre doute il diffère, et la copie est refaite.
 */
class TemoinDeCopie(private val dbPath: String, suffixe: String) : MemoireDeSauvegarde {
    private val fichier = "$dbPath.$suffixe".toPath()

    override fun etat(): String? = lireOuNull(TAG, "État de la base illisible") {
        // Un WAL vide ne contient rien : SQLite le crée à chaque ouverture
        val wal = "$dbPath-wal".toPath().takeIf { (FileSystem.SYSTEM.metadataOrNull(it)?.size ?: 0L) > 0L }
        etatDuFichier(dbPath.toPath())?.let { base -> "$base ${wal?.let(::etatDuFichier) ?: "-"}" }
    }

    override fun copieAJour(): String? = lireOuNull(TAG, "Témoin de copie illisible ($fichier)") {
        if (!FileSystem.SYSTEM.exists(fichier)) return@lireOuNull null
        val lignes = FileSystem.SYSTEM.read(fichier) { readUtf8() }.lines()
        lignes.getOrNull(1)?.takeIf { it.isNotBlank() && lignes[0] == etat() }
    }

    override fun noter(etat: String, copie: String) {
        lireOuNull(TAG, "Témoin de copie non écrit ($fichier)") {
            FileSystem.SYSTEM.write(fichier) { writeUtf8("$etat\n$copie") }
        }
    }

    private companion object {
        const val TAG = "TemoinDeCopie"
    }
}

/** Copie `.bak` de la base [dbPath] : rien à refaire si ni elle ni la base n'ont changé. */
internal class TemoinDuBak(private val dbPath: String) {
    private val temoin = TemoinDeCopie(dbPath, "bak.etat")

    private fun bak(): String? = etatDuFichier("$dbPath.bak".toPath())

    fun aJour(): Boolean = temoin.copieAJour().let { it != null && it == bak() }

    fun noter() {
        temoin.noter(temoin.etat() ?: return, bak() ?: return)
    }
}
