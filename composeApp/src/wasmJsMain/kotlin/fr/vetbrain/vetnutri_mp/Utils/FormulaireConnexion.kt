package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Components.EtatFormulaireConnexion
import fr.vetbrain.vetnutri_mp.Components.FormulaireConnexionNavigateur
import kotlinx.serialization.json.Json

// Formulaire `#connexion` de index.html : vrais champs, vus par le gestionnaire de mots de passe.

/** La page lit tous les champs : ceux qui gardent leur valeur par défaut sont écrits aussi. */
private val JSON_AVEC_DEFAUTS = Json { encodeDefaults = true }

private fun formulairePresentJs(): Boolean = js("!!document.getElementById('connexion')")

/** Branche une fois l'envoi du formulaire et ses boutons. */
private fun brancherJs(
        onEnvoi: (String, String, String) -> Unit, onAutreCompte: () -> Unit, onInscription: () -> Unit
): Unit = js(
        """{
        const el = (id) => document.getElementById(id);
        const f = el('connexion'); const email = el('connexion-email'); const mdp = el('connexion-mdp');
        const code = el('connexion-totp'); const voir = el('connexion-voir');
        const montrer = (visible) => {
            mdp.type = visible ? 'text' : 'password';
            voir.setAttribute('aria-pressed', visible ? 'true' : 'false');
        };
        f.addEventListener('submit', (e) => {
            e.preventDefault();
            if (f.dataset.occupe === '1') return;
            // Champ oublié : désigné, et prêt à être rempli ; l'application dit ce qui manque
            const vides = [email, mdp].filter((c) => !c.value.trim());
            [email, mdp].forEach((c) => c.setAttribute('aria-invalid', vides.includes(c) ? 'true' : 'false'));
            if (vides.length) { vides[0].focus(); }
            // Le navigateur ne retient qu'un mot de passe masqué
            montrer(false);
            onEnvoi(email.value, mdp.value, code.value);
        });
        [email, mdp].forEach((c) => c.addEventListener('input', () => c.setAttribute('aria-invalid', 'false')));
        // Le champ garde le curseur, et le clavier tactile reste ouvert
        voir.addEventListener('mousedown', (e) => e.preventDefault());
        voir.addEventListener('click', () => montrer(mdp.type === 'password'));
        el('connexion-autre-compte').addEventListener('click', () => {
            mdp.value = '';
            code.value = '';
            onAutreCompte();
        });
        el('connexion-inscription').addEventListener('click', () => onInscription());
    }"""
)

/** Remplit et montre le formulaire ; [etat] : [EtatFormulaireConnexion] en JSON. Textes posés en texte brut, jamais en HTML. */
private fun afficherJs(etat: String): Unit = js(
        """{
        const v = JSON.parse(etat);
        const el = (id) => document.getElementById(id);
        const texte = (id, valeur) => { const e = el(id); e.textContent = valeur || ''; e.hidden = !valeur; };
        const f = el('connexion');
        const dejaMontre = !f.hidden;
        const repondu = f.dataset.occupe === '1' && !v.enCours;
        const etape = v.totpDemande ? 'code' : 'identifiants';
        const nouvelleEtape = f.dataset.etape !== etape;
        document.documentElement.lang = v.langue;
        texte('connexion-titre', v.titre);
        texte('connexion-intro', v.intro);
        texte('connexion-info', v.info);
        texte('connexion-erreur', v.erreur);
        texte('connexion-auteur', v.auteur);
        texte('connexion-gratuit', v.gratuit);
        texte('connexion-email-libelle', v.libelleEmail);
        texte('connexion-mdp-libelle', v.libelleMotDePasse);
        texte('connexion-totp-libelle', v.libelleTotp);
        texte('connexion-totp-intro', v.introTotp);
        texte('connexion-sans-compte', v.sansCompte);
        texte('connexion-ressources-titre', v.titreRessources);
        texte('connexion-actualites-titre', v.titreActualites);
        el('connexion-actualites-liste').replaceChildren(...v.actualites.map((a) => {
            const li = document.createElement('li');
            const quand = document.createElement('span');
            quand.className = 'date';
            quand.textContent = a.date;
            li.append(quand, a.texte);
            return li;
        }));
        el('connexion-actualites').hidden = v.actualites.length === 0;
        const voir = el('connexion-voir');
        voir.title = v.libelleVoir;
        voir.setAttribute('aria-label', v.libelleVoir);
        // Code demandé : adresse et mot de passe restent ceux déjà saisis (lecture seule, pour
        // que le navigateur garde le formulaire entier en vue).
        f.dataset.etape = etape;
        el('connexion-totp-bloc').hidden = !v.totpDemande;
        el('connexion-email').readOnly = v.totpDemande;
        el('connexion-mdp').readOnly = v.totpDemande;
        const bouton = (id, libelle) => { const b = el(id); b.textContent = libelle; b.disabled = v.enCours; };
        bouton('connexion-envoyer', v.libelleConnexion);
        bouton('connexion-inscription', v.libelleInscription);
        bouton('connexion-autre-compte', v.libelleAutreCompte);
        el('connexion-autre-compte').hidden = !v.totpDemande;
        // Libellé dans le <span> du lien s'il en a un, à côté de son dessin
        const lien = (id, libelle, adresse) => {
            const a = el(id);
            (a.querySelector('span') || a).textContent = libelle;
            a.href = adresse;
        };
        lien('connexion-conditions', v.libelleConditions, v.adresseConditions);
        lien('connexion-confidentialite', v.libelleConfidentialite, v.adresseConfidentialite);
        lien('connexion-guide', v.libelleGuide, v.adresseGuide);
        lien('connexion-guide-en-ligne', v.libelleGuideEnLigne, v.adresseGuideEnLigne);
        lien('connexion-telecharger', v.libelleTelecharger, v.adresseTelecharger);
        lien('connexion-acces-public', v.libelleAccesPublic, v.adresseAccesPublic);
        lien('connexion-examen', v.libelleExamen, v.adresseExamen);
        lien('connexion-oubli', v.libelleMotDePasseOublie, v.adresseMotDePasseOublie);
        lien('connexion-cours', v.libelleCours, v.adresseCours);
        // Continuer avec Google / Apple : la page part chez le fournisseur (même onglet).
        const externe = (id, libelle, adresse) => {
            const a = el(id);
            lien(id, libelle, adresse);
            a.hidden = !adresse;
            if (!adresse) { a.removeAttribute('href'); }
            a.setAttribute('aria-disabled', v.enCours ? 'true' : 'false');
        };
        externe('connexion-google', v.libelleGoogle, v.adresseGoogle);
        externe('connexion-apple', v.libelleApple, v.adresseApple);
        texte('connexion-ou', (v.adresseGoogle || v.adresseApple) ? v.libelleOu : '');
        f.dataset.occupe = v.enCours ? '1' : '0';
        f.hidden = false;
        // Curseur là où la saisie continue : code demandé, mot de passe refusé, ou adresse à l'ouverture
        if (v.enCours) { return; }
        if (v.totpDemande) { if (nouvelleEtape || repondu) { el('connexion-totp').select(); } }
        else if (!dejaMontre || nouvelleEtape) { el('connexion-email').focus(); }
        else if (repondu && v.erreur) { el('connexion-mdp').select(); }
    }"""
)

/** Cache le formulaire et vide les champs secrets. */
private fun masquerJs(): Unit = js(
        """{
        const f = document.getElementById('connexion');
        if (!f) return;
        f.hidden = true;
        delete f.dataset.etape;
        document.getElementById('connexion-mdp').value = '';
        document.getElementById('connexion-totp').value = '';
    }"""
)

/**
 * Connexion acceptée : là où le navigateur le permet (Chrome, Edge), l'identifiant lui est
 * proposé tout de suite ; ailleurs, il le déduit du formulaire envoyé puis retiré.
 */
private fun proposerIdentifiantJs(): Unit = js(
        """{
        const email = document.getElementById('connexion-email');
        const mdp = document.getElementById('connexion-mdp');
        if (!email || !mdp || !email.value || !mdp.value) return;
        try {
            if (window.PasswordCredential && navigator.credentials && navigator.credentials.store) {
                const identifiant = new PasswordCredential({ id: email.value, password: mdp.value });
                navigator.credentials.store(identifiant).catch(() => {});
            }
        } catch (e) { }
    }"""
)

/** Formulaire de connexion de la page, s'il y figure (absent de `?galerie`). */
fun formulaireConnexionDeLaPage(): FormulaireConnexionNavigateur? =
        if (formulairePresentJs()) FormulairePage() else null

private class FormulairePage : FormulaireConnexionNavigateur {
    private var onConnecter: (String, String, String) -> Unit = { _, _, _ -> }
    private var onAutreCompte: () -> Unit = {}
    private var onInscription: () -> Unit = {}

    init {
        brancherJs(
                { email, motDePasse, code -> onConnecter(email, motDePasse, code) },
                { onAutreCompte() }, { onInscription() }
        )
    }

    override fun afficher(
            etat: EtatFormulaireConnexion,
            onConnecter: (String, String, String) -> Unit,
            onAutreCompte: () -> Unit,
            onInscription: () -> Unit
    ) {
        this.onConnecter = onConnecter
        this.onAutreCompte = onAutreCompte
        this.onInscription = onInscription
        afficherJs(JSON_AVEC_DEFAUTS.encodeToString(etat))
    }

    override fun masquer() = masquerJs()

    override fun connexionReussie() = proposerIdentifiantJs()
}
