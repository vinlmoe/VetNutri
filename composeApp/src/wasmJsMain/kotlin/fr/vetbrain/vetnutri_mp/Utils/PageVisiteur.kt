package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.AccesPublics.ANCRE_ACCES_PUBLIC
import fr.vetbrain.vetnutri_mp.Examens.ANCRE_EXAMEN
import fr.vetbrain.vetnutri_mp.Examens.MemoireDuPoste

private val ANCRE_SEULE = ANCRE_ACCES_PUBLIC.removeSuffix("=")

/** La page est celle d'un visiteur sans compte (`#tp`, `#tp=<code>`). */
fun accesPublicDemande(ancre: String): Boolean = ancre == ANCRE_SEULE || ancre.startsWith(ANCRE_ACCES_PUBLIC)

/** La page est celle d'un étudiant en épreuve (`#examen`, `#examen=<code>`). */
fun epreuveDemandee(ancre: String): Boolean = ancre == ANCRE_EXAMEN || ancre.startsWith("$ANCRE_EXAMEN=")

/**
 * L'application d'un compte et la page d'un visiteur ne vivent jamais dans la même page : passer de
 * l'une à l'autre, ou changer de code dans l'adresse, recharge tout (mémoire vidée, session relue).
 */
fun rechargerSiLAccesPublicChange(): Unit = js(
        """{
        const visite = (h) => /^#(tp|examen)(=|$)/.test(h);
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

/** Quitte l'accès public ou l'épreuve : page de connexion, dans une page neuve. */
fun quitterAccesPublic(): Unit = js(
        """{
        history.replaceState(null, '', window.location.pathname + window.location.search);
        window.location.reload();
    }"""
)

/** Quitte la page sans compte pour « Mes TD », où l'étudiant copie les fiches dans son espace (page neuve). */
fun copierLeTd(code: String): Unit = js(
        """{
        const page = window.location.pathname + window.location.search;
        history.replaceState(null, '', page + '#td=' + encodeURIComponent(code));
        window.location.reload();
    }"""
)

private fun lireJetonJs(): String? = js("sessionStorage.getItem('vetnutri-epreuve')")

private fun garderJetonJs(jeton: String?): Unit = js(
        """{
        if (jeton === null) sessionStorage.removeItem('vetnutri-epreuve');
        else sessionStorage.setItem('vetnutri-epreuve', jeton);
    }"""
)

/** Jeton gardé par l'onglet : il survit au rechargement de la page, pas à sa fermeture. */
object MemoireDeLOnglet : MemoireDuPoste {
    override var jeton: String?
        get() = lireJetonJs()
        set(valeur) = garderJetonJs(valeur)
}
