package fr.vetbrain.vetnutri_mp.Utils

// Fonctions du navigateur utilisées par la version web (interopérabilité Kotlin/Wasm ↔ JavaScript).

/** Origine de la page (`https://app.exemple.fr`) : l'API est sur la même origine. */
fun origineDuSite(): String = js("window.location.origin")

/** Ancre de l'adresse de la page (`#inscription` : lien d'un courriel d'invitation). */
fun ancreDeLaPage(): String = js("(window.location.hash || '')")

/** Retire l'ancre de l'adresse, sans recharger la page ni ajouter d'entrée à l'historique. */
fun effacerAncreDeLaPage(): Unit =
        js("{ history.replaceState(null, '', window.location.pathname + window.location.search); }")

/** Langue préférée du navigateur (`fr-FR`, `en-US`…). */
fun langueDuNavigateur(): String = js("(navigator.language || 'fr')")

/**
 * Ouvre une adresse dans un nouvel onglet. Seules les adresses `https:` (et `http:`, `mailto:`)
 * passent : une adresse `javascript:` ou `data:` s'exécuterait dans la page de l'application.
 */
internal fun ouvrirAdresse(url: String) {
    if (adresseOuvrable(url)) ouvrirOngletJs(url.trim())
}

/** Vrai si [url] ouvre une page ou un courriel, sans rien exécuter. */
internal fun adresseOuvrable(url: String): Boolean {
    val adresse = url.trim().lowercase()
    return adresse.startsWith("https://") || adresse.startsWith("http://") || adresse.startsWith("mailto:")
}

private fun ouvrirOngletJs(url: String): Unit = js("{ window.open(url, '_blank', 'noopener,noreferrer'); }")

/**
 * Copie [texte]. Le navigateur peut refuser l'accès direct au presse-papiers (page sans HTTPS, autorisation refusée,
 * clic trop ancien) : on passe alors par un champ caché sélectionné, comme le ferait Ctrl+C.
 */
internal fun copierDansPressePapiers(texte: String): Unit = js(
        """{
        const parSelection = () => {
            const actif = document.activeElement;
            const champ = document.createElement('textarea');
            champ.value = texte;
            champ.setAttribute('readonly', '');
            champ.style.position = 'fixed';
            champ.style.opacity = '0';
            document.body.appendChild(champ);
            champ.select();
            try { document.execCommand('copy'); } catch (e) { console.warn('Copie impossible', e); }
            champ.remove();
            if (actif && actif.focus) { actif.focus(); }
        };
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(texte).catch(parSelection);
        } else {
            parSelection();
        }
        }"""
)

/** Vrai si le navigateur tourne sous Windows. */
internal fun estSousWindows(): Boolean = js("(navigator.userAgent || '').indexOf('Windows') >= 0")

/** Téléphone ou tablette : le pointeur principal est le doigt, pas une souris. */
internal fun pointeurEstLeDoigt(): Boolean = js("!!window.matchMedia && window.matchMedia('(pointer: coarse)').matches")

/** Retire le message d'attente de `index.html` une fois l'interface affichée. */
fun masquerAttente(): Unit = js("{ const e = document.getElementById('attente'); if (e) { e.remove(); } }")

/**
 * Saisie de texte : Compose place le texte d'un champ dans un élément `contenteditable` caché et
 * suppose qu'il ne contient qu'un nœud texte. Quand le navigateur l'a scindé (frappe rapide,
 * édition native), `Selection.setBaseAndExtent` lève « There is no child at offset … » ; l'erreur
 * remonte dans Compose et le champ n'accepte plus aucune touche. Le correctif rassemble le contenu
 * en un seul nœud texte puis place la sélection (bornée) dessus, sans jamais lever d'exception.
 */
fun corrigerSelectionDesChamps(): Unit = js(
        """{
        const proto = window.Selection && window.Selection.prototype;
        if (!proto || proto.__vetnutriSelection) { return; }
        const origine = proto.setBaseAndExtent;
        const borne = (n, o) => Math.max(0, Math.min(o, n.nodeType === 3 ? n.length : n.childNodes.length));
        proto.setBaseAndExtent = function (a, ao, f, fo) {
            try {
                return origine.call(this, a, ao, f, fo);
            } catch (e) {
                try {
                    const champ = a && (a.nodeType === 1 ? a : a.parentNode);
                    if (champ && champ.isContentEditable && f && (f === champ || f.parentNode === champ)) {
                        champ.textContent = champ.textContent;
                        const t = champ.firstChild;
                        if (t) { return origine.call(this, t, Math.min(ao, t.length), t, Math.min(fo, t.length)); }
                        return origine.call(this, champ, 0, champ, 0);
                    }
                    return origine.call(this, a, borne(a, ao), f, borne(f, fo));
                } catch (e2) {
                    return undefined;
                }
            }
        };
        proto.__vetnutriSelection = true;
    }"""
)

/**
 * Frappe plus rapide que l'affichage (appareil lent) : Compose traite les touches à l'image suivante,
 * puis réécrit le champ caché avec son état. Une touche arrivée entre-temps disparaissait alors du
 * champ, et la suivante s'insérait une place trop tôt : « Partiel » devenait « Patielr », y compris
 * dans un mot de passe. Tant qu'une touche attend, la réécriture (texte et sélection) est différée :
 * le navigateur, qui a déjà appliqué la frappe, garde le bon curseur. L'état de Compose est remis
 * après [pause] ms sans frappe s'il n'a pas été réécrit d'ici là (caractère refusé par l'écran).
 *
 * Retour à la ligne en fin de texte : le navigateur y voit la fin du champ et insère la frappe
 * suivante AVANT lui (« Bonjour », Entrée, « merci » donnait « Bonjourmerci » suivi d'un retour). Un
 * second retour, dans le champ caché seulement, lui fait garder la nouvelle ligne ; Compose ne relit
 * pas ce texte, et borne une sélection qui irait jusque-là.
 * À appeler après [corrigerSelectionDesChamps].
 */
fun garderLaFrappeRapide(pause: Int = 400): Unit = js(
        """{
        if (window.__vetnutriFrappe) { return; }
        window.__vetnutriFrappe = true;
        const texte = Object.getOwnPropertyDescriptor(Node.prototype, 'textContent');
        const proto = window.Selection.prototype;
        const selection = proto.setBaseAndExtent;
        const suivis = new WeakMap();
        const avecFin = (v) => v && v.endsWith('\n') ? v + '\n' : v;
        const remettre = (champ, e) => {
            const t = avecFin(e.texte); const s = e.sel;
            e.texte = null; e.sel = null;
            if (!champ.isConnected) { return; }
            if (t !== null && t !== texte.get.call(champ)) { texte.set.call(champ, t); }
            const n = champ.firstChild;
            if (s) { selection.call(window.getSelection(), n || champ, n ? s[0] : 0, n || champ, n ? s[1] : 0); }
        };
        const attendre = (champ, e) => {
            clearTimeout(e.minuterie);
            e.minuterie = setTimeout(() => {
                if (e.enAttente) { attendre(champ, e); } else if (e.texte !== null || e.sel) { remettre(champ, e); }
            }, pause);
        };
        const suivre = (champ) => {
            const e = { enAttente: false, texte: null, sel: null, minuterie: 0 };
            suivis.set(champ, e);
            Object.defineProperty(champ, 'textContent', {
                configurable: true,
                get() { return texte.get.call(champ); },
                set(v) {
                    if (e.enAttente) { e.texte = v; attendre(champ, e); return; }
                    e.texte = null; e.sel = null;
                    texte.set.call(champ, avecFin(v));
                }
            });
            // Texte déjà en place à l'ouverture du champ : le curseur ne bouge pas
            const n = champ.firstChild;
            if (n && n.nodeType === 3 && n.data.endsWith('\n')) { n.appendData('\n'); }
            return e;
        };
        const estChampCache = (n) => !!n && !!n.classList && n.classList.contains('compose-backing-field');
        const touche = (evt) => {
            // Les flèches déplacent aussi le curseur du champ caché
            if (evt.type === 'keydown' && evt.key !== 'ArrowLeft' && evt.key !== 'ArrowRight') { return; }
            const champ = evt.composedPath()[0];
            if (!estChampCache(champ)) { return; }
            const e = suivis.get(champ) || suivre(champ);
            if (e.texte !== null || e.sel) { attendre(champ, e); }
            if (!e.enAttente) {
                e.enAttente = true;
                // Même image que le traitement de Compose, juste avant lui
                requestAnimationFrame(() => { e.enAttente = false; });
            }
        };
        document.addEventListener('beforeinput', touche, true);
        document.addEventListener('keydown', touche, true);
        proto.setBaseAndExtent = function (a, ao, f, fo) {
            const champ = a && (a.nodeType === 1 ? a : a.parentNode);
            // Compose vient d'ouvrir ce champ : il y a mis son texte, puis place le curseur
            const e = champ && (suivis.get(champ) || (estChampCache(champ) ? suivre(champ) : null));
            if (e) {
                if (e.enAttente) { e.sel = [ao, fo]; attendre(champ, e); return undefined; }
                if (e.texte !== null) { e.sel = [ao, fo]; remettre(champ, e); return undefined; }
                e.sel = null;
            }
            return selection.call(this, a, ao, f, fo);
        };
    }"""
)

/**
 * Enregistrement refusé par le serveur (conflit, refus, panne réseau) : l'exception remonte jusqu'à
 * la coroutine de l'écran, qui s'arrête là, après que `BaseEnLigne` a montré le message à
 * l'utilisateur (`UserErrors`). kotlinx.coroutines la signale alors au navigateur comme erreur non
 * traitée (`reportError`) : elle est notée en avertissement au lieu d'une erreur de la page.
 */
fun noterErreursDejaSignalees(): Unit = js(
        """{
        const connues = [
            'SyncException', 'ConflitEnLigneException', 'RefusEnLigneException', 'ReseauException', 'ApiException'
        ];
        window.addEventListener('error', (evt) => {
            const e = evt.error;
            if (e && connues.indexOf(e.name) >= 0) {
                evt.preventDefault();
                console.warn('VetNutri : enregistrement refusé (' + e.name + ') : ' + e.message);
            }
        });
    }"""
)

/**
 * Fermer ou recharger la page demande confirmation tant que [aConfirmer] est vrai (le texte est
 * celui du navigateur).
 */
fun confirmerFermeture(aConfirmer: () -> Boolean): Unit = js(
        """{
        window.addEventListener('beforeunload', (evt) => {
            if (aConfirmer()) { evt.preventDefault(); evt.returnValue = true; }
        });
    }"""
)
