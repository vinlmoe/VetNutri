package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Components.EtatFormulaireConnexion
import fr.vetbrain.vetnutri_mp.Components.FormulaireConnexionNavigateur
import kotlinx.serialization.json.Json

// Formulaire `#connexion` de index.html : vrais champs, vus par le gestionnaire de mots de passe.

private fun formulairePresentJs(): Boolean = js("!!document.getElementById('connexion')")

/** Branche une fois l'envoi du formulaire et le bouton d'inscription. */
private fun brancherJs(onEnvoi: (String, String, String) -> Unit, onInscription: () -> Unit): Unit = js(
        """{
        const f = document.getElementById('connexion');
        f.addEventListener('submit', (e) => {
            e.preventDefault();
            if (f.dataset.occupe === '1') return;
            const email = document.getElementById('connexion-email').value;
            const mdp = document.getElementById('connexion-mdp').value;
            const code = document.getElementById('connexion-totp').value;
            if (!email || !mdp) return;
            onEnvoi(email, mdp, code);
        });
        document.getElementById('connexion-inscription').addEventListener('click', () => onInscription());
    }"""
)

/** Remplit et montre le formulaire. Un appel JavaScript ne prend que des valeurs simples, d'où leur nombre. */
private fun afficherJs(
        titre: String, intro: String, info: String, libelleEmail: String, libelleMotDePasse: String,
        introTotp: String, libelleTotp: String, totpDemande: Boolean, erreur: String, enCours: Boolean,
        libelleConnexion: String, libelleInscription: String,
        libelleConditions: String, adresseConditions: String,
        libelleConfidentialite: String, adresseConfidentialite: String,
        libelleGuide: String, adresseGuide: String, libelleGuideEnLigne: String, adresseGuideEnLigne: String,
        libelleTelecharger: String, adresseTelecharger: String,
        libelleOu: String, libelleGoogle: String, adresseGoogle: String, libelleApple: String, adresseApple: String,
        libelleAccesPublic: String, adresseAccesPublic: String, auteur: String,
        gratuit: String, libelleOubli: String, adresseOubli: String, libelleCours: String, adresseCours: String,
        titreActualites: String, actualites: String
): Unit = js(
        """{
        const el = (id) => document.getElementById(id);
        const texte = (id, valeur) => { const e = el(id); e.textContent = valeur; e.hidden = !valeur; };
        const f = el('connexion');
        const dejaMontre = !f.hidden;
        texte('connexion-titre', titre);
        texte('connexion-intro', intro);
        texte('connexion-info', info);
        texte('connexion-erreur', erreur);
        texte('connexion-auteur', auteur);
        texte('connexion-gratuit', gratuit);
        // Actualités : [[date, texte], …], posées en texte brut (jamais en HTML).
        const nouvelles = JSON.parse(actualites);
        el('connexion-actualites-titre').textContent = titreActualites;
        el('connexion-actualites-liste').replaceChildren(...nouvelles.map(([date, contenu]) => {
            const li = document.createElement('li');
            const quand = document.createElement('span');
            quand.className = 'date';
            quand.textContent = date;
            li.append(quand, contenu);
            return li;
        }));
        el('connexion-actualites').hidden = nouvelles.length === 0;
        el('connexion-email-libelle').textContent = libelleEmail;
        el('connexion-mdp-libelle').textContent = libelleMotDePasse;
        el('connexion-totp-libelle').textContent = libelleTotp;
        texte('connexion-totp-intro', totpDemande ? introTotp : '');
        el('connexion-totp-bloc').hidden = !totpDemande;
        // Code demandé : adresse et mot de passe restent ceux déjà saisis (lecture seule, pour
        // que le navigateur garde le formulaire entier en vue).
        el('connexion-email').readOnly = totpDemande;
        el('connexion-mdp').readOnly = totpDemande;
        el('connexion-envoyer').textContent = libelleConnexion;
        el('connexion-envoyer').disabled = enCours;
        el('connexion-inscription').textContent = libelleInscription;
        el('connexion-inscription').disabled = enCours;
        const lien = (id, libelle, adresse) => { const a = el(id); a.textContent = libelle; a.href = adresse; };
        lien('connexion-conditions', libelleConditions, adresseConditions);
        lien('connexion-confidentialite', libelleConfidentialite, adresseConfidentialite);
        lien('connexion-guide', libelleGuide, adresseGuide);
        lien('connexion-guide-en-ligne', libelleGuideEnLigne, adresseGuideEnLigne);
        lien('connexion-telecharger', libelleTelecharger, adresseTelecharger);
        lien('connexion-acces-public', libelleAccesPublic, adresseAccesPublic);
        lien('connexion-oubli', libelleOubli, adresseOubli);
        lien('connexion-cours', libelleCours, adresseCours);
        // Continuer avec Google / Apple : la page part chez le fournisseur (même onglet).
        const externe = (id, libelle, adresse) => {
            const a = el(id);
            a.hidden = !adresse;
            a.textContent = libelle;
            if (adresse) { a.href = adresse; } else { a.removeAttribute('href'); }
            a.setAttribute('aria-disabled', enCours ? 'true' : 'false');
        };
        externe('connexion-google', libelleGoogle, adresseGoogle);
        externe('connexion-apple', libelleApple, adresseApple);
        texte('connexion-ou', (adresseGoogle || adresseApple) ? libelleOu : '');
        f.dataset.occupe = enCours ? '1' : '0';
        f.hidden = false;
        if (totpDemande && !enCours) { el('connexion-totp').focus(); }
        else if (!dejaMontre) { el('connexion-email').focus(); }
    }"""
)

/** Cache le formulaire et vide les champs secrets. */
private fun masquerJs(): Unit = js(
        """{
        const f = document.getElementById('connexion');
        if (!f) return;
        f.hidden = true;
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
    private var onInscription: () -> Unit = {}

    init {
        brancherJs({ email, motDePasse, code -> onConnecter(email, motDePasse, code) }, { onInscription() })
    }

    override fun afficher(
            etat: EtatFormulaireConnexion,
            onConnecter: (String, String, String) -> Unit,
            onInscription: () -> Unit
    ) {
        this.onConnecter = onConnecter
        this.onInscription = onInscription
        afficherJs(
                etat.titre, etat.intro, etat.info.orEmpty(), etat.libelleEmail, etat.libelleMotDePasse,
                etat.introTotp, etat.libelleTotp, etat.totpDemande, etat.erreur.orEmpty(), etat.enCours,
                etat.libelleConnexion, etat.libelleInscription,
                etat.libelleConditions, etat.adresseConditions,
                etat.libelleConfidentialite, etat.adresseConfidentialite,
                etat.libelleGuide, etat.adresseGuide, etat.libelleGuideEnLigne, etat.adresseGuideEnLigne,
                etat.libelleTelecharger, etat.adresseTelecharger,
                etat.libelleOu, etat.libelleGoogle, etat.adresseGoogle, etat.libelleApple, etat.adresseApple,
                etat.libelleAccesPublic, etat.adresseAccesPublic, etat.auteur,
                etat.gratuit, etat.libelleMotDePasseOublie, etat.adresseMotDePasseOublie,
                etat.libelleCours, etat.adresseCours, etat.titreActualites,
                Json.encodeToString(etat.actualites.map { listOf(it.date, it.texte) })
        )
    }

    override fun masquer() = masquerJs()

    override fun connexionReussie() = proposerIdentifiantJs()
}
