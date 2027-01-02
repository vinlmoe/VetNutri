package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.FichierJson
import kotlin.io.encoding.Base64
import kotlin.js.Promise
import kotlinx.coroutines.await

// Fichiers dans la version web : ouverture par un <input type="file"> (le navigateur ne donne que
// le contenu des fichiers choisis), enregistrement par téléchargement, impression d'un document
// HTML (« Enregistrer au format PDF » de la boîte d'impression du navigateur).

/**
 * Ouvre le sélecteur de fichiers ; la promesse donne le nombre de fichiers lus (gardés côté JavaScript,
 * en texte ou en base64), ou -1 si l'utilisateur annule. Un fichier illisible est rendu vide.
 */
private fun choisirJs(accepter: String, plusieurs: Boolean, enBase64: Boolean): Promise<JsNumber> = js(
        """new Promise((resolve) => {
        const base64 = async (f) => {
            const octets = new Uint8Array(await f.arrayBuffer());
            let binaire = '';
            for (let i = 0; i < octets.length; i += 32768) {
                binaire += String.fromCharCode.apply(null, octets.subarray(i, i + 32768));
            }
            return btoa(binaire);
        };
        const entree = document.createElement('input');
        entree.type = 'file';
        entree.accept = accepter;
        entree.multiple = plusieurs;
        entree.style.display = 'none';
        document.body.appendChild(entree);
        let fini = false;
        entree.addEventListener('change', async () => {
            fini = true;
            const lus = [];
            for (const f of Array.from(entree.files || [])) {
                let contenu = '';
                try {
                    contenu = await (enBase64 ? base64(f) : f.text());
                } catch (e) { console.warn('Lecture impossible', e); }
                lus.push({ nom: f.name, contenu: contenu });
            }
            entree.remove();
            globalThis.__vetnutriFichiers = lus;
            resolve(lus.length);
        });
        entree.addEventListener('cancel', () => { if (!fini) { entree.remove(); resolve(-1); } });
        entree.click();
    })"""
)

private fun nomFichierJs(i: Int): String = js("((globalThis.__vetnutriFichiers || [])[i] || {}).nom || ''")

private fun contenuFichierJs(i: Int): String = js("((globalThis.__vetnutriFichiers || [])[i] || {}).contenu || ''")

private fun oublierFichiersJs(): Unit = js("{ globalThis.__vetnutriFichiers = undefined; }")

private suspend fun choisir(accepter: String, plusieurs: Boolean, enBase64: Boolean): List<FichierJson>? {
    val nombre = choisirJs(accepter, plusieurs, enBase64).await<JsNumber>().toInt()
    if (nombre < 0) return null
    return try {
        List(nombre) { FichierJson(nomFichierJs(it), contenuFichierJs(it)) }
    } finally {
        oublierFichiersJs()
    }
}

/** Fichiers choisis par l'utilisateur ([accepter] : extensions, `.json`), ou null s'il annule. */
suspend fun choisirFichiers(accepter: String, plusieurs: Boolean): List<FichierJson>? =
        choisir(accepter, plusieurs, enBase64 = false)

/** Fichier des types [accepter] choisi par l'utilisateur, en base64 ; null s'il annule. */
suspend fun choisirEnBase64(accepter: String): String? =
        choisir(accepter, plusieurs = false, enBase64 = true)
                ?.firstOrNull()?.contenu?.takeIf { it.isNotEmpty() }

private fun blobTexteJs(contenu: String, typeMime: String): JsAny = js("new Blob([contenu], { type: typeMime })")

private fun blobOctetsJs(base64: String, typeMime: String): JsAny = js(
        """(() => {
        const binaire = atob(base64);
        const octets = new Uint8Array(binaire.length);
        for (let i = 0; i < binaire.length; i++) { octets[i] = binaire.charCodeAt(i); }
        return new Blob([octets], { type: typeMime });
    })()"""
)

private fun telechargerJs(blob: JsAny, nomFichier: String): Unit = js(
        """{
        const lien = document.createElement('a');
        lien.href = URL.createObjectURL(blob);
        lien.download = nomFichier;
        document.body.appendChild(lien);
        lien.click();
        lien.remove();
        setTimeout(() => URL.revokeObjectURL(lien.href), 10000);
    }"""
)

/** Fait télécharger [contenu] au navigateur sous le nom [nomFichier] (export choisi par l'utilisateur). */
internal fun telechargerTexte(contenu: String, nomFichier: String, typeMime: String) =
        telechargerJs(blobTexteJs(contenu, typeMime), nomFichier)

/** Fait télécharger des octets (archive, image) sous le nom [nomFichier]. */
internal fun telechargerOctets(contenu: ByteArray, nomFichier: String, typeMime: String) =
        telechargerJs(blobOctetsJs(Base64.encode(contenu), typeMime), nomFichier)

/**
 * Imprime le document [html] dans un cadre caché de la page : la boîte d'impression du navigateur
 * propose « Enregistrer au format PDF ». Pas de nouvelle fenêtre (bloquée hors d'un clic). Cadre
 * isolé (`sandbox` sans `allow-scripts`) : le document peut contenir du HTML écrit par d'autres.
 */
fun imprimerHtml(html: String): Unit = js(
        """{
        const ancien = document.getElementById('vetnutri-impression');
        if (ancien) { ancien.remove(); }
        const cadre = document.createElement('iframe');
        cadre.id = 'vetnutri-impression';
        cadre.setAttribute('aria-hidden', 'true');
        // Sans allow-scripts : aucun script du document (conseils partagés, HTML brut) ne
        // s'exécute, même si la politique de sécurité du site manque.
        cadre.setAttribute('sandbox', 'allow-same-origin allow-modals');
        cadre.style.position = 'fixed';
        cadre.style.right = '0';
        cadre.style.bottom = '0';
        cadre.style.width = '0';
        cadre.style.height = '0';
        cadre.style.border = '0';
        cadre.onload = () => {
            setTimeout(() => {
                try {
                    // Le compte rendu (données de l'animal et du client) ne reste pas dans la
                    // page après l'impression : cadre retiré à la fermeture de la boîte.
                    cadre.contentWindow.addEventListener('afterprint', () => cadre.remove());
                    cadre.contentWindow.focus();
                    cadre.contentWindow.print();
                } catch (e) { console.warn(e); cadre.remove(); }
            }, 200);
        };
        cadre.srcdoc = html;
        document.body.appendChild(cadre);
    }"""
)

/** Retire le cadre d'impression s'il est encore là (fin de session). */
fun retirerCadreImpression(): Unit = js(
        """{
        const cadre = document.getElementById('vetnutri-impression');
        if (cadre) { cadre.remove(); }
    }"""
)
