package fr.vetbrain.vetnutri_mp.Utils

/** Texte à écrire dans du HTML ou du XML, contenu ou attribut, sans qu'il puisse y ouvrir une balise. */
internal fun String.echapperHtml(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

/** Comme [echapperHtml], les retours à la ligne conservés. Pas pour un attribut. */
internal fun String.enHtml(): String = echapperHtml().replace("\n", "<br/>")
