# Conseils mis en forme dans les documents

Un conseil personnalisé (`HtmlSection`) est un texte mis en forme, enregistré une fois et joint au choix à un compte
rendu ou à une ordonnance.

| Étape | Fichier |
| --- | --- |
| Modèle : section, blocs (paragraphe, titre, liste, tableau, HTML brut), mise en forme | `HtmlSectionModels.kt` |
| Édition bloc par bloc | `Components/RichTextEditor.kt`, écrans `ConseilsPersonnalisesView` et `ConseilEditView` |
| Enregistrement | `ConseilRepository` et `DatabaseConseilRepository` |
| Conversion en HTML, textes échappés | `HtmlSectionParser.kt` |
| Nettoyage du HTML brut (scripts, adresses distantes) | `AssainisseurHtml.kt` |
| Insertion dans le document | `HtmlDocumentBuilder.kt`, par `ExportData.htmlSections` |

Le HTML produit est figé par `DocumentsFigesTest` (`desktopTest/resources/documents`) : un changement voulu se fait en y
recopiant le fichier écrit dans `build/documents`.
