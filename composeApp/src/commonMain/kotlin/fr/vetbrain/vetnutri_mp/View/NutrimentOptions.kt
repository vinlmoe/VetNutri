package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.translate

/**
 * Nutriment proposé par les graphiques des aliments ; [nutriment] null : aucun. [libelle] est son nom français, que
 * la recherche accepte dans toutes les langues. [key] est aussi lue par les documents.
 */
data class NutrimentOption(val key: String, val libelle: String, val nutriment: Nutrient?) {
    /** Nom dans la langue de l'interface. */
    val displayName: String get() = nutriment?.let(::nomTraduitNutriment) ?: translate("commun.aucun")

    val unit: String get() = nutriment?.unite.orEmpty()
}

/** Nutriments proposés, « Aucun » d'abord ; les rapports et les énergies calculées n'en sont pas. */
internal val NUTRIMENT_OPTIONS = listOf(
    NutrimentOption("", "Aucun", null),

    // Nutriments principaux
    NutrimentOption("humidite", "Humidité", NutrientMain.HUMIDITE),
    NutrimentOption("proteine", "Protéines", NutrientMain.PROTEINE),
    NutrimentOption("lipide", "Lipides", NutrientMain.LIPIDE),
    NutrimentOption("glucide", "Glucides", NutrientMain.GLUCIDE),
    NutrimentOption("ena", "ENA", NutrientMain.ENA),
    NutrimentOption("cellulose", "Cellulose brute", NutrientMain.CELLULOSE),
    NutrimentOption("cendre", "Cendres", NutrientMain.CENDRE),
    NutrimentOption("energie", "Énergie", NutrientMain.ENERGIE),
    NutrimentOption("sucre", "Sucres", NutrientMain.SUCRE),
    NutrimentOption("amidon", "Amidon", NutrientMain.AMIDON),
    NutrimentOption("fibresol", "Fibre soluble", NutrientMain.FIBRESOL),
    NutrimentOption("fibretot", "Fibre totale", NutrientMain.FIBRETOT),
    NutrimentOption("ndf", "NDF", NutrientMain.NDF),
    NutrimentOption("adf", "ADF", NutrientMain.ADF),
    NutrimentOption("adl", "Lignine (ADL)", NutrientMain.ADL),
    NutrimentOption("dm", "Matière sèche", NutrientMain.DM),

    // Minéraux
    NutrimentOption("calcium", "Calcium", NutrientMacro.CAL),
    NutrimentOption("phosphore", "Phosphore", NutrientMacro.PHOS),
    NutrimentOption("magnesium", "Magnésium", NutrientMacro.MG),
    NutrimentOption("sodium", "Sodium", NutrientMacro.NA),
    NutrimentOption("potassium", "Potassium", NutrientMacro.K),
    NutrimentOption("chlore", "Chlore", NutrientMacro.CHL),

    // Oligo-éléments
    NutrimentOption("fer", "Fer", NutrientMin.FE),
    NutrimentOption("cuivre", "Cuivre", NutrientMin.CU),
    NutrimentOption("zinc", "Zinc", NutrientMin.ZN),
    NutrimentOption("manganese", "Manganèse", NutrientMin.MN),
    NutrimentOption("iode", "Iode", NutrientMin.I),
    NutrimentOption("selenium", "Sélénium", NutrientMin.SE),

    // Vitamines
    NutrimentOption("vitamine_a", "Vitamine A", NutrientVitam.VITA),
    NutrimentOption("vitamine_c", "Vitamine C", NutrientVitam.VITC),
    NutrimentOption("vitamine_d", "Vitamine D", NutrientVitam.VITD),
    NutrimentOption("vitamine_e", "Vitamine E", NutrientVitam.VITE),
    NutrimentOption("vitamine_k", "Vitamine K", NutrientVitam.VITK),
    NutrimentOption("vitamine_b1", "Thiamine (B1)", NutrientVitam.VITB1),
    NutrimentOption("vitamine_b2", "Riboflavine (B2)", NutrientVitam.VITB2),
    NutrimentOption("vitamine_b3", "Niacine (B3)", NutrientVitam.VITB3),
    NutrimentOption("vitamine_b5", "Acide pantothénique (B5)", NutrientVitam.VITB5),
    NutrimentOption("vitamine_b6", "Pyridoxine (B6)", NutrientVitam.VITB6),
    NutrimentOption("vitamine_b8", "Biotine (B8)", NutrientVitam.VITB8),
    NutrimentOption("vitamine_b9", "Acide folique (B9)", NutrientVitam.VITB9),
    NutrimentOption("vitamine_b12", "Cyanocobalamine (B12)", NutrientVitam.VITB12),
    NutrimentOption("choline", "Choline", NutrientVitam.CHOLINE),
    NutrimentOption("retinol", "Rétinol", NutrientVitam.RETINOL),
    NutrimentOption("betacarotene", "Bêta-carotène", NutrientVitam.BETACAR),

    // Acides gras
    NutrimentOption("agsature", "Acides gras saturés", NutrientLipid.AGSATURE),
    NutrimentOption("agmono", "Acides gras mono-insaturés", NutrientLipid.AGMONO),
    NutrimentOption("agpoly", "Acides gras poly-insaturés", NutrientLipid.AGPOLY),
    NutrimentOption("ag40", "C4:0", NutrientLipid.AG40),
    NutrimentOption("ag60", "C6:0", NutrientLipid.AG60),
    NutrimentOption("ag80", "C8:0", NutrientLipid.AG80),
    NutrimentOption("ag100", "C10:0", NutrientLipid.AG100),
    NutrimentOption("ag120", "C12:0", NutrientLipid.AG120),
    NutrimentOption("ag140", "C14:0", NutrientLipid.AG140),
    NutrimentOption("ag160", "C16:0", NutrientLipid.AG160),
    NutrimentOption("ag180", "C18:0", NutrientLipid.AG180),
    NutrimentOption("ag181", "C18:1-n9", NutrientLipid.AG181),
    NutrimentOption("ag182", "C18:2-n6", NutrientLipid.AG182),
    NutrimentOption("ag183", "C18:3-n3", NutrientLipid.AG183),
    NutrimentOption("ag204", "C20:4-n6", NutrientLipid.AG204),
    NutrimentOption("ag205", "EPA", NutrientLipid.AG205),
    NutrimentOption("ag226", "DHA", NutrientLipid.AG226),
    NutrimentOption("cholesterol", "Cholestérol", NutrientLipid.CHOL),
    NutrimentOption("omega3", "Oméga 3", NutrientLipid.O3),
    NutrimentOption("omega6", "Oméga 6", NutrientLipid.O6),
    NutrimentOption("epadha", "EPA et DHA", NutrientLipid.EPADHA),

    // Acides aminés
    NutrimentOption("alanine", "Alanine", AAEnum.ALANINE),
    NutrimentOption("arginine", "Arginine", AAEnum.ARGININE),
    NutrimentOption("asparagine", "Asparagine", AAEnum.ASPARAGINE),
    NutrimentOption("asparate", "Asparate", AAEnum.ASPARATE),
    NutrimentOption("cysteine", "Cystéine", AAEnum.CYSTEINE),
    NutrimentOption("glutamate", "Glutamate", AAEnum.GLUTAMATE),
    NutrimentOption("glutamine", "Glutamine", AAEnum.GLUTAMINE),
    NutrimentOption("glycine", "Glycine", AAEnum.GLYCINE),
    NutrimentOption("histidine", "Histidine", AAEnum.HISTIDINE),
    NutrimentOption("isoleucine", "Isoleucine", AAEnum.ISOLEUCINE),
    NutrimentOption("leucine", "Leucine", AAEnum.LEUCINE),
    NutrimentOption("lysine", "Lysine", AAEnum.LYSINE),
    NutrimentOption("methionine", "Méthionine", AAEnum.METHIONINE),
    NutrimentOption("phenylalanine", "Phénylalanine", AAEnum.PHENYLALANINE),
    NutrimentOption("proline", "Proline", AAEnum.PROLINE),
    NutrimentOption("pyrrolysine", "Pyrrolysine", AAEnum.PYRROLYSINE),
    NutrimentOption("selenocysteine", "Sélénocystéine", AAEnum.SELENOCYSTEINE),
    NutrimentOption("serine", "Sérine", AAEnum.SERINE),
    NutrimentOption("threonine", "Thréonine", AAEnum.THREONINE),
    NutrimentOption("tryptophane", "Tryptophane", AAEnum.TRYPTOPHANE),
    NutrimentOption("tyrosine", "Tyrosine", AAEnum.TYROSINE),
    NutrimentOption("valine", "Valine", AAEnum.VALINE),

    // Autres nutriments
    NutrimentOption("taurine", "Taurine", NutrientOther.TAURINE),
    NutrimentOption("carnitine", "L-Carnitine", NutrientOther.CARNITINE),
    NutrimentOption("fos", "FOS", NutrientOther.FOS),
    NutrimentOption("mos", "MOS", NutrientOther.MOS),
    NutrimentOption("saccharose", "Saccharose", NutrientOther.SUCR),
    NutrimentOption("fructose", "Fructose", NutrientOther.FRUCT),
    NutrimentOption("lactose", "Lactose", NutrientOther.LACT),
    NutrimentOption("maltose", "Maltose", NutrientOther.MALT),
    NutrimentOption("acide_oxalique", "Acide Oxalique", NutrientOther.AcOx),
    NutrimentOption("galactose", "Galactose", NutrientOther.GAL),
    NutrimentOption("glucose", "Glucose", NutrientOther.GLUCOSE),
    NutrimentOption("dextrose", "Dextrose", NutrientOther.DEXTROSE)
)

private val optionsParCle = NUTRIMENT_OPTIONS.associateBy { it.key }

/** Option d'une clé de [NUTRIMENT_OPTIONS]. */
internal fun optionNutriment(key: String): NutrimentOption = optionsParCle.getValue(key)

/** Nutriment d'une clé de [NUTRIMENT_OPTIONS] ; null : aucun ou inconnu. */
internal fun nutrimentDeCle(key: String): Nutrient? = optionsParCle[key]?.nutriment
