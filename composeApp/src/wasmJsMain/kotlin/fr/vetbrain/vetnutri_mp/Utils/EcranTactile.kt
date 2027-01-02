package fr.vetbrain.vetnutri_mp.Utils

// Écran tactile (tablette, téléphone, stylet) : défauts de Compose et des navigateurs corrigés dans la page.

/**
 * Doigt ou stylet dont la levée n'est pas arrivée jusqu'à Compose : événement omis par le navigateur
 * (Safari), geste du stylet repris par le navigateur, erreur pendant le traitement du geste. Compose
 * le croit toujours posé, et envoie tous les touchers suivants à l'écran où il était : une fenêtre
 * ouverte ensuite ne reçoit plus rien (les touchers la traversent, le clavier ne s'ouvre pas).
 *
 * Un toucher `isPrimary` est le seul doigt posé, et `touches` est vide quand tous sont levés : tout
 * autre doigt encore connu de Compose est alors annulé, avant qu'il ne traite le nouveau toucher.
 */
internal fun oublierLesTouchersPerdus(): Unit = js(
        """{
        const poses = new Set();
        let erreur = false;
        let tousLeves = false;
        const canevas = (evt) => {
            const cible = evt.composedPath()[0];
            return evt.pointerType !== 'mouse' && cible && cible.nodeName === 'CANVAS' ? cible : null;
        };
        window.addEventListener('pointerdown', (evt) => {
            const cible = canevas(evt);
            if (!cible) { return; }
            if (evt.isPrimary || tousLeves) {
                const perdus = Array.from(poses);
                poses.clear();
                // Compose n'oublie un doigt que pour le type « touch », stylet compris
                perdus.forEach((id) => cible.dispatchEvent(
                    new PointerEvent('pointercancel', { pointerId: id, pointerType: 'touch' })
                ));
            }
            tousLeves = false;
            poses.add(evt.pointerId);
        }, true);
        window.addEventListener('pointermove', (evt) => { if (canevas(evt)) { poses.add(evt.pointerId); } }, true);
        window.addEventListener('error', () => { erreur = true; }, true);
        ['pointerup', 'pointercancel'].forEach((nom) => {
            window.addEventListener(nom, () => { erreur = false; }, true);
            // Après Compose : la levée n'est acquise que s'il l'a traitée jusqu'au bout
            window.addEventListener(nom, (evt) => {
                const ignoree = nom === 'pointercancel' && evt.pointerType === 'pen';
                if (canevas(evt) && !erreur && !ignoree) { poses.delete(evt.pointerId); }
            });
        });
        ['touchend', 'touchcancel'].forEach((nom) => {
            window.addEventListener(nom, (evt) => { tousLeves = evt.touches.length === 0; }, { capture: true, passive: true });
        });
    }"""
)

/**
 * Clavier tactile de l'iPad et de l'iPhone : il ne s'ouvre que pour un champ activé pendant le geste.
 * Compose active bien le champ pendant le toucher, puis l'active une seconde fois à l'image suivante ;
 * WebKit ne garde que la dernière demande faite avant l'affichage (commit 64ee64ba), et celle-là, hors
 * du geste, laisse le clavier fermé. Un champ déjà actif n'est donc plus réactivé hors d'un geste.
 */
internal fun garderLeClavierTactile(): Unit = js(
        """{
        let geste = false;
        ['pointerdown', 'pointerup', 'touchstart', 'touchend', 'mousedown', 'mouseup', 'click'].forEach((nom) => {
            window.addEventListener(nom, () => { geste = true; }, true);
            window.addEventListener(nom, () => { geste = false; });
        });
        const activer = HTMLElement.prototype.focus;
        HTMLElement.prototype.focus = function () {
            if (!geste && this.classList.contains('compose-backing-field') &&
                this.getRootNode().activeElement === this) { return undefined; }
            return activer.apply(this, arguments);
        };
    }"""
)

/**
 * Safari fait défiler la page pour montrer le champ au-dessus du clavier, et la laisse parfois décalée
 * une fois le clavier fermé : l'écran est coupé en haut, et les touchers tombent à côté. La page ne
 * défile jamais d'elle-même : sans champ actif ni clavier, elle est remise en place.
 */
internal fun recadrerApresLeClavier(): Unit = js(
        """{
        const vue = window.visualViewport;
        if (!vue) { return; }
        const racine = document.documentElement;
        const enSaisie = () => {
            let e = document.activeElement;
            while (e && e.shadowRoot && e.shadowRoot.activeElement) { e = e.shadowRoot.activeElement; }
            return !!e && (e.isContentEditable || e.nodeName === 'INPUT' || e.nodeName === 'TEXTAREA');
        };
        const recadrer = () => {
            // Page agrandie par pincement : elle se déplace à la main
            if (enSaisie() || vue.scale > 1.01 || racine.clientHeight - vue.height > 60) { return; }
            if (vue.offsetTop > 1 || window.scrollY || racine.scrollTop || document.body.scrollTop) {
                racine.scrollTop = 0;
                document.body.scrollTop = 0;
                window.scrollTo(0, 0);
            }
        };
        vue.addEventListener('resize', recadrer);
        // Le clavier met environ un quart de seconde à se replier
        window.addEventListener('focusout', () => { setTimeout(recadrer, 400); });
    }"""
)
