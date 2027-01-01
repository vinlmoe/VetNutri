# Comprendre les calculs

Cette section explique les chiffres affichés dans l’onglet **Rations**, avec les valeurs de Filou.

## Le poids de calcul

Les besoins sont calculés sur le **poids idéal** s’il est saisi, sinon sur le poids actuel. L’estimation proposée dans la consultation considère que chaque point de NEC au-dessus de 5 correspond à 10 % de poids en trop :

```math
\text{poids idéal estimé} = \frac{\text{poids} \times 100}{100 + (\text{NEC} - 5) \times 10}
\qquad\text{Filou : } \frac{32 \times 100}{120} = 26{,}67\ \text{kg}
```

Pour un cheval, un point de NEC correspond à 4 % de poids : un cheval de 500 kg noté 7/9 a un poids idéal estimé de 463 kg.

## Du poids au besoin énergétique

1.  Le **poids métabolique** tient compte du fait que les besoins n’augmentent pas proportionnellement au poids :

    ```math
    P_{\text{mét}} = P^{0{,}75} \qquad\text{Filou : } 32^{0{,}75} = 13{,}45\ \text{kg}^{0{,}75}
    ```

2.  Le **besoin énergétique à l’entretien** (BEE) applique l’équation du référentiel. Pour le référentiel de l’exemple :

    ```math
    \text{BEE} = 130 \times P^{0{,}75} = 130 \times 13{,}45 = 1749\ \text{kcal/j}
    ```

3.  Le **K calculé** est le produit des coefficients K1 à K5 et du coefficient d’ajustement.
4.  Le **besoin énergétique** (BE) est le BEE multiplié par K, plus les besoins supplémentaires liés à une maladie ou à une activité :

    ```math
    \text{BE} = \text{BEE} \times K + \text{besoins supplémentaires (maladie, activité)}
    ```

    L’activité habituelle est déjà dans K. Les besoins supplémentaires viennent des références complémentaires de la consultation, quand elles ont une équation d’**Énergie complémentaire** : pour un chien, *Déplacement long* ajoute l’énergie de l’effort, d’après la distance parcourue et le poids porté. Sans elles, $`\text{BE} = \text{BEE} \times K`$.

> **À retenir**
>
> Dans l’exemple, le poids idéal a été laissé vide : les calculs portent sur 32 kg. Avec 26,67 kg, le BEE tomberait à $`130 \times 26{,}67^{0{,}75} \approx 1525`$ kcal/j.

## L’énergie apportée par les aliments

L’énergie d’un aliment vient, dans l’ordre :

1.  de la valeur saisie pour l’espèce dans la fiche de l’aliment ou, si aucune espèce n’a la sienne, de la valeur générale ;
2.  sinon de l’équation de densité énergétique du référentiel : pour le chien, l’équation des aliments commerciaux (aliments complets ou complémentaires), sinon l’équation d’Atwater (aliments bruts).

Sans énergie saisie, et si le référentiel n’a pas d’équation pour ce type d’aliment, l’énergie est inconnue.

L’équation des aliments commerciaux du chien tient compte des fibres :

```math
\text{EM (kcal/100 g)} = \bigl(5{,}7\,P + 9{,}4\,L + 4{,}1\,(\text{ENA} + C)\bigr)
\times \frac{91{,}2 - 1{,}43\,\dfrac{100\,C}{100 - H}}{100} - 1{,}04\,P
```

avec $`P`$ les protéines, $`L`$ les lipides, $`C`$ la cellulose brute et $`H`$ l’humidité, en %.

- Si la cellulose brute n’est pas renseignée, la **fibre totale** la remplace.
- Si l’ENA n’est pas renseigné, il est calculé : $`100 - P - H - C - \text{cendres} - L`$. La cellulose approchée y est retirée, pour ne pas compter les fibres deux fois.

Exemple : un lait pour chiot à 33 % de protéines, 39 % de lipides, 19,5 % d’ENA, 3 % d’humidité et 0,5 % de fibre totale apporte 541,7 kcal/100 g, soit 1083 kcal pour 200 g.

L’origine de l’énergie suit la même distinction : 3,5, 8,5 et 3,5 kcal par gramme de protéines, de lipides et d’ENA pour un aliment complet ou complémentaire, 4, 9 et 4 pour les autres. Une ration additionne ses aliments.

## Le bilan énergétique

```math
\text{Couverture} = \frac{\text{énergie apportée}}{\text{BE}}
\qquad\qquad
K_{\text{observé}} = \frac{\text{énergie apportée}}{\text{BEE}}
```

Avec 675 g : $`1725 / 1749 = 99~\%`$ et $`K_{\text{observé}} = 0{,}99`$. Le K observé indique quel coefficient la ration applique réellement ; comparez-le au K calculé.

## Les apports

Les apports sont exprimés dans l’unité du référentiel. En « pour 1000 kcal de besoin », l’apport journalier est rapporté au **besoin énergétique à l’entretien** (BEE), et non à l’énergie de la ration :

```math
\text{apport (g/1000 kcal)} = \frac{\text{apport journalier (g/j)}}{\text{BEE (kcal/j)}} \times 1000
```

Les seuils du référentiel étant exprimés de la même façon, la comparaison revient à confronter l’apport journalier au besoin journalier de l’animal. Filou, avec 675 g d’un aliment à 30 % de protéines : $`202{,}5 / 1749 \times 1000 = 116`$ g/1000 kcal.

> **À retenir**
>
> Si la ration ne couvre que la moitié du besoin énergétique, chaque apport est divisé par deux par rapport à ce qu’il serait avec la bonne quantité. D’où la règle : **l’énergie d’abord**.

## Les alertes

| **Message (au survol de l’icône)**             | **Signification**                                                                                        |
|:-----------------------------------------------|:---------------------------------------------------------------------------------------------------------|
| Carence : apport inférieur au minimum          | sous le seuil minimal du référentiel.                                                                    |
| Carence : apport inférieur à l’optimum minimum | au-dessus du minimum, mais sous l’optimum.                                                               |
| Excès : apport supérieur à l’optimum maximum   | au-dessus de l’optimum (flèche rouge).                                                                   |
| Informations incomplètes                       | la composition d’au moins un aliment ne renseigne pas ce nutriment : l’apport réel peut être plus élevé. |

La section **Analyses et ratios** donne les rapports K/Na, Ca/P, oméga-6/oméga-3 et Zn/Cu, calculés sur la ration entière et arrondis au centième (Ca/P = 1,1 / 0,8 = 1,38).

---

← [Cas pratique : la ration de Filou, pas à pas](Cas-pratique-Filou.md) · → [Aller plus loin avec les rations](Aller-plus-loin-avec-les-rations.md) · [Sommaire](README.md)

---

Guide de VetNutri 3.4.4. Les animaux, propriétaires et valeurs des captures sont fictifs. © Sébastien Lefebvre, VetBrain
