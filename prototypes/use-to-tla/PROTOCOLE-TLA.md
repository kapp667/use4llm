# Protocole : transformer USE pour en dériver un modèle TLA+

Ce plan cherche à savoir dans quelle mesure on peut transformer USE, son langage et son vérificateur, pour qu'il accepte tout ce dont TLA+ a besoin, afin qu'un modèle TLA+ se dérive d'un modèle USE. On coche chaque case avec sa preuve. Chaque décision prend une ligne dans `protocole-log.tsv`. Un agent qui reprend le travail lit ces deux fichiers avant tout le reste.

## L'objectif

USE est l'objet qu'on transforme. Le USE actuel et le ModelValidator ne sont pas la référence.

Pour chaque notion dont TLA+ a besoin, la question est triple :

1. Le langage USE peut-il l'écrire, ou que faut-il lui ajouter ?
2. Le vérificateur de USE peut-il l'exécuter, ou que faut-il lui ajouter ?
3. Combien coûte l'ajout, et qu'est-ce qui reste impossible ?

La fidélité se juge ensuite contre le USE transformé, dont la sémantique aura été définie exprès. Elle se juge aussi contre une référence qui ne dépend pas de USE : la même sonde écrite à la main en TLA+ ou en PlusCal.

Le ModelValidator sert seulement à contrôler que les modèles de test sont bien formés, et seulement si ce contrôle vaut son coût.

## Les skills appliquées et leur trace

| Skill | Ce qu'elle a produit | Ce que ça a changé |
|---|---|---|
| `principle-attack-the-premise` | Une sonde dans USE 7.5 : `!openter` refuse une opération qui a un corps SOIL. Les appels sur une opération décrite par son seul contrat s'emboîtent, mais ne se croisent pas. | La route « annoter puis rejouer avec `openter` » n'existe pas aujourd'hui. Ce n'est pas un échec de l'hypothèse, c'est un manque du vérificateur à chiffrer. |
| `figure-it-out`, phase de cadrage | Le critère de fin, l'étendue et le niveau de rigueur, dans la section suivante | L'analyse préliminaire précède toute modification du langage. |
| `sharpen` | Les quatre réponses de la section « Creuser la question » | Un juge indépendant de USE, la sonde écrite à la main en TLA+ ou en PlusCal, remplace la conformité à USE 7.5. Le travail part des définitions de TLA+ et du source de USE, pas des résumés de la session. |
| `reframe` | En cours : les termes du domaine et les travaux voisins, avec leurs sources | à remplir |
| `principle-exhaust-the-design-space` | Pour chaque manque, deux ou trois façons de l'ajouter, à comparer | Aucune notation n'est choisie avant l'inventaire. |

## Le cadrage de l'analyse préliminaire

**Critère de fin.** L'inventaire est fini quand chaque notion de la liste de référence de TLA+ a une ligne complète :

- ce que le langage USE en offre aujourd'hui, avec le fichier et la ligne ;
- ce que le vérificateur de USE en fait aujourd'hui, avec le fichier et la ligne ;
- l'ajout nécessaire dans le langage, et l'ajout nécessaire dans le vérificateur ;
- la règle de dérivation vers TLA+ ;
- la classe de coût : rien, annotation, métamodèle, grammaire ou évaluateur ;
- la sonde qui prouverait l'ajout.

**Étendue.** Une douzaine de notions, chacune vue du côté du langage et du côté du vérificateur. Deux agents travaillent en parallèle, chacun dans son propre fichier.

**Rigueur.** Moyenne pour l'inventaire, qui ne change rien. Élevée pour la suite, parce qu'un changement de sémantique du langage se défait mal. Pour ces changements, on appliquera la skill `architect`.

## Creuser la question, avec `sharpen`

1. **Ce que ferait un professionnel.** Une analyse d'écart sémantique, notion par notion, entre la sémantique de TLA+ (états, actions, comportements, pas de bégaiement, équité) et celle de USE (état du système, exécution des instructions SOIL, pile d'appels). Puis une traduction dont la correspondance est énoncée, et pas seulement montrée sur des exemples. Il étudierait aussi les ponts qui existent déjà vers TLA+.
2. **La matière brute.** Les définitions de TLA+ et le manuel de PlusCal, où les étiquettes marquent les pas atomiques. La grammaire de USE (`*.gpart`), son métamodèle (`uml/mm`) et son exécution (`MSystem`, les classes d'instructions SOIL). Pas les résumés de cette session.
3. **Les méthodes et les outils.** Un tableau des écarts, notion par notion. Pour chaque ajout, le plus petit changement du fork et un modèle-sonde. TLC comme juge en aval. Le shell de USE transformé pour exécuter la nouvelle sémantique.
4. **Ce qui prouvera, en dehors de nous, que c'est juste.** TLC accepte la spec dérivée et trouve les défauts placés exprès. La même sonde écrite à la main en TLA+ ou en PlusCal donne le même espace d'états et les mêmes verdicts. Le USE transformé exécute le même scénario et s'accorde pas à pas.

## La liste de référence des notions TLA+

L'inventaire la complète si les sources en font apparaître d'autres.

1. Variables et état
2. État initial, `Init`
3. Actions, gardes et effets
4. Granularité des pas : où une opération se coupe, comme les étiquettes de PlusCal
5. Processus ou appelants concurrents
6. Non-déterminisme : choix d'une valeur, choix d'une action
7. Attente sur une condition, comme `await`
8. Environnement : ce que le monde extérieur peut faire
9. Bégaiement et cadre : ce qu'une action ne change pas
10. Équité faible et forte
11. Propriétés temporelles : toujours, finalement, mène à
12. Invariants et propriétés de sûreté
13. Correspondance de raffinement entre deux niveaux de modèle
14. Constantes, bornes, valeurs de modèle et symétrie

## Phase A : analyse préliminaire, en cours

- [ ] Inventaire des écarts, avec preuves dans le source de USE, dans `analyse/ecarts.md`
- [ ] Termes et travaux voisins, avec leurs sources, dans `analyse/sources.md`
- [ ] Synthèse : les manques classés par coût et par risque, et les deux ou trois façons de combler chacun
- [ ] Les phases suivantes, conçues à partir de la synthèse et non avant

## Les mesures déjà faites

- USE 7.5 refuse `!openter` sur une opération qui a un corps SOIL (mesuré).
- Pour une opération décrite seulement par son contrat, deux appels ouverts l'un dans l'autre marchent, et un ordre croisé est refusé (mesuré).
- USE 7.5 retire quand même un appel de la pile après un `opexit` raté. C'est le bug use4llm#6, corrigé sur le `develop` du fork (mesuré).
