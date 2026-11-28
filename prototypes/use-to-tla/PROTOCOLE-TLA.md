# Protocole de test de l'hypothèse TLA+

Ce plan teste la thèse de `HYPOTHESE-TLA.md`. On coche chaque case avec sa preuve. Chaque décision prend une ligne dans `protocole-log.tsv`, avec son heure, la phase, le choix, la raison, la preuve et le résultat. Un agent qui reprend le travail lit ces deux fichiers avant tout le reste.

## L'hypothèse, sous forme vérifiable

Il existe une notation du découpage d'une opération pour laquelle quatre conditions tiennent, sur chaque modèle-sonde :

1. TLC trouve chaque défaut placé exprès ;
2. TLC ne signale rien sur le jumeau corrigé ;
3. USE rejoue chaque trace de TLC, avec le même état et le même verdict à chaque pas ;
4. chaque scénario USE est un comportement de la spec.

L'hypothèse tombe si aucune notation ne passe la condition 3 sans changer l'évaluateur de USE. Le coût du plugin devient alors ce changement.

## Ce que la phase 0 a mesuré

- USE 7.5 refuse `!openter` sur une opération qui a un corps SOIL : « is defined by a soil statement and cannot be entered with openter ».
- Pour une opération décrite seulement par son contrat, deux appels ouverts l'un dans l'autre marchent, et la course « vérifier puis écrire » se rejoue.
- Un ordre croisé est refusé : `opexit` ferme l'appel le plus récent.
- USE 7.5 retire quand même un appel de la pile après un `opexit` raté. C'est le bug use4llm#6, corrigé sur le `develop` du fork.

## Les notations comparées

- **C.** L'opération SOIL est coupée en deux opérations, vérifier puis valider, reliées par un attribut d'état. USE l'exécute aujourd'hui avec des appels ordinaires.
- **B.** L'opération est décrite seulement par son contrat, et l'effet est joué entre l'entrée et la sortie. USE exécute les appels emboîtés. TLC ne sait pas énumérer ce qu'une postcondition permet, donc l'effet doit être donné.
- **A.** Une annotation sur l'opération SOIL. USE ne l'exécute pas. Il faut d'abord définir et coder dans le fork ce que veut dire entrer dans une opération SOIL.

## Les modèles-sondes

Quatre défauts, chacun dans un modèle fautif et dans son jumeau corrigé, soit 8 modèles. Chaque verdict attendu est écrit dans le modèle avant tout run.

- Vérifier puis écrire : deux enregistrements du même nom.
- Mise à jour perdue : deux lectures, puis deux écritures du même compteur.
- Précondition périmée : la capacité réduite entre la vérification et l'effet.
- Invariant qui ne tient que si les appels ne se chevauchent pas.

## Phase 1 : base et outils

- [ ] Dépend de : rien.
- [ ] Fichiers : `ops-probe/concurrency/` (les 8 modèles et leurs verdicts attendus), `HYPOTHESE-TLA.md` (la ligne « couper un appel en entrée puis sortie »).
- [ ] Changement : reconstruire l'environnement, écrire le corpus, corriger le rapport.
- [ ] Résultat : `translator/scripts/ops-oracle.sh` redonne les résultats committés, sans les colonnes de temps. Les 8 modèles se chargent dans USE.
- [ ] Vérification : la sortie de l'oracle comparée aux TSV committés, et le log de chargement des 8 modèles.

## Phase 2 : notation C

- [ ] Dépend de : phase 1.
- [ ] Fichiers : `ops-probe/concurrency/C/`, et le traducteur seulement s'il le faut.
- [ ] Changement : écrire la version C de chaque modèle et la traduire.
- [ ] Résultat : les conditions 1 à 4 relevées pour chacun des 8 modèles.
- [ ] Vérification : chaque trace de TLC rejouée avec `translator/scripts/replay.py`. Pour chaque run, les états et le temps, et la borne qui limite le run.
- [ ] Point d'arrêt : rapport au propriétaire avant la phase 3.

## Phase 3 : notation B

- [ ] Dépend de : phase 2.
- [ ] Changement : la version B de chaque modèle, et ce que le traducteur doit produire pour l'effet.
- [ ] Résultat et vérification : comme en phase 2.

## Phase 4 : notation A

- [ ] Dépend de : phase 3. Le travail se fait sur la branche de session de use4llm, à partir de `develop`, qui contient la correction de use4llm#6.
- [ ] Changement : concevoir la sémantique d'entrée dans une opération SOIL avec la skill `architect`, puis coder la plus petite version.
- [ ] Résultat et vérification : le même corpus, sur ce build de USE.

## Phase 5 : conclusion

- [ ] Comparer les notations sur la fidélité, les défauts trouvés, les fausses alertes, le travail demandé à l'auteur et le coût dans le langage.
- [ ] Faire attaquer la conclusion par la skill `interrogate`.
- [ ] Mettre à jour `HYPOTHESE-TLA.md`.
