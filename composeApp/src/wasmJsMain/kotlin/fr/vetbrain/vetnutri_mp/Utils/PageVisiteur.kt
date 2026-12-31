package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.AccesPublics.ANCRE_ACCES_PUBLIC

private val ANCRE_SEULE = ANCRE_ACCES_PUBLIC.removeSuffix("=")

/** La page est celle d'un visiteur sans compte (`#tp`, `#tp=<code>`). */
fun accesPublicDemande(ancre: String): Boolean = ancre == ANCRE_SEULE || ancre.startsWith(ANCRE_ACCES_PUBLIC)

/**
 * L'application d'un compte et la page d'un visiteur ne vivent jamais dans la même page : passer de
 * l'une à l'autre, ou changer de code dans l'adresse, recharge tout (mémoire vidée, session relue).
 */
fun rechargerSiLAccesPublicChange(): Unit = js(
        """{
        const visite = (h) => h === '#tp' || h.startsWith('#tp=');
        window.addEventListener('hashchange', (e) => {
            const avant = new URL(e.oldURL).hash, apres = new URL(e.newURL).hash;
            if (avant !== apres && (visite(avant) || visite(apres))) window.location.reload();
        });
    }"""
)

/** Code ouvert, gardé dans l'adresse : la page se recharge et se met en favori. Pas de nouvelle entrée d'historique. */
fun garderCodeDansLAdresse(code: String): Unit = js(
        """{
        const page = window.location.pathname + window.location.search;
        history.replaceState(history.state, '', page + '#tp=' + encodeURIComponent(code));
    }"""
)

/** Quitte l'accès public : page de connexion, dans une page neuve. */
fun quitterAccesPublic(): Unit = js(
        """{
        history.replaceState(null, '', window.location.pathname + window.location.search);
        window.location.reload();
    }"""
)
