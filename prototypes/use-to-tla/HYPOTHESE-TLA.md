# L'hypothèse TLA+ : bilan du 28/11/2026

Ce bilan reprend les analyses et les expériences d'une session de travail sur le prototype. Il garde les conclusions, pas les fichiers de travail, qui n'ont pas été conservés. Chaque affirmation porte une étiquette :

- **mesuré** : une exécution faite ce jour-là, par la session ou par un agent qu'elle a lancé ;
- **lu** : un fichier cité, avec sa ligne quand elle compte ;
- **déduit** : un raisonnement ;
- **de mémoire** : une connaissance générale non vérifiée.

## La question

Le fork use4llm existe pour donner à un LLM des outils de vérification formelle, dans un flux où le modèle USE, l'implémentation et les mises à jour du modèle restent liés. Le ModelValidator vérifie déjà des états. La question est de savoir si le fork peut étendre USE avec les notations qu'il faut pour qu'un modèle se traduise fidèlement en TLA+, et ce que TLA+ apporterait alors.

## La réponse courte

C'est faisable, avec deux réserves.

- Une partie de ce que TLA+ demande devra être écrite par l'auteur du modèle, et ne pourra jamais être déduite du modèle. C'est le cas de l'endroit où le vrai code coupe une opération en plusieurs pas.
- La fidélité ne se prouve que si le USE du fork sait lui-même exécuter la nouvelle notation. C'est l'inconnue principale.

## Ce que la traduction sait déjà faire

- L'état, les invariants OCL, les pré et postconditions et une partie de SOIL se traduisent sans désaccord avec USE : 357 invariants distincts dans 37 modèles, 0 désaccord. Ce chiffre vient d'un run antérieur de `translator/all.sh`, qui n'a pas été relancé le 28/11 (lu, `translator/results/evidence.tsv` et `REPORT.md:283`).
- Chaque appel d'opération SOIL devient un seul pas atomique, `Spec == Init /\ [][Next]_vars`, sans équité (lu, `Ops.java:234`). TLC essaie les appels entiers dans tous les ordres, jamais des morceaux d'appel.

## Ce que les expériences du 28/11 ont montré

### 1. Les défauts que TLA+ trouve le mieux sont entre deux pas

On a ajouté à `birth` dans civstat une précondition d'unicité du nom. La spec générée, avec un pas par appel, ne trouve aucune erreur sur 385 états distincts. Une spec écrite à la main, où chaque appel vérifie le nom puis l'écrit en deux pas, viole `NameIsUnique` avec un contre-exemple de 5 états (mesuré). La même chose vaut pour `marry` dans une spec écrite à la main : aucune erreur en un pas, `MultHusband` violé en deux pas (mesuré).

### 2. Le défaut phare du prototype, USE le montre seul

Le doublon de nom que le README attribue à TLC apparaît dans USE avec quatre commandes : créer deux personnes, deux `birth('Ada', #female)`, puis `check`. USE répond `Person::nameIsUnique: FAILED` (mesuré). TLC apporte seulement la recherche automatique de la suite d'appels.

### 3. TLC fait ce que Filmstrip avec le ModelValidator ne fait pas

- La commande `filmstrip` du shell impose la variante de transformation qui produit des rôles redéfinis (lu, `TransformIntoFilmstripCommand.java` du plugin FilmstripTransformation). Le ModelValidator refuse toute navigation vers un rôle redéfini par son ancien nom, avec `Cannot find attribute ...`. Un modèle de quelques lignes le reproduit (mesuré). D'après l'agent qui a lu le source, les variantes compatibles avec le ModelValidator ne sont proposées que dans l'interface graphique. Ce point n'a pas été revérifié.
- Filmstrip ne traduit que les contrats, jamais les corps SOIL, et n'écrit aucune règle de non-changement (lu par un agent dans le modèle généré). Sans ces règles ajoutées à la main, le ModelValidator trouve des « solutions » que USE contredit au rejeu (mesuré par un agent, 3 cas sur civstat).
- Sur t121, le corps de `inc2` ajoute 2 alors que sa postcondition promet 1. TLC le trouve. Le ModelValidator répond `UNSATISFIABLE`, alors que le même but sans la postcondition est `SATISFIABLE` (mesuré).
- Sur civstat à 3 personnes, `nameIsUnique` exclu, TLC montre en 1,2 s qu'aucun invariant de mariage n'est violé, sur 11 161 états. Avec des règles de non-changement complètes, le ModelValidator n'avait pas répondu au bout de 550 s (mesuré par un agent, non relancé).

### 4. Sur trois modèles neufs, le prototype bute sur sa couverture

Un agent qui ne connaissait pas TLC a écrit trois modèles réalistes, de réservation de salles, de boutique et de bibliothèque, avec leurs scénarios de test. Tous les scénarios passent (mesuré). Ses propres tests avaient déjà trouvé un vrai défaut de conception dans la bibliothèque, et il l'a corrigé (mesuré).

- Le prototype refuse 18 opérations sur 28 (mesuré), dont toutes celles qui créent des objets. Les causes sont `for` sur une séquence, `any`, l'insertion dans une composition, `oclIsNew`, `sortedBy` et l'appel d'opération dans un corps.
- Le traducteur laisse les compositions hors de l'état TLA+, mais traduit quand même les invariants qui les lisent. TLC échoue alors en les évaluant (mesuré).
- `tlaops` ne sait pas partir d'un état construit par USE, alors que l'encodeur d'états de `tla` sait le produire (lu, `REPORT.md:166` ; mesuré pour `tlaops`). Sans un état de départ injecté à la main, les runs ne donnent que des faux positifs ou des explorations vides (mesuré).
- Avec cet état de départ, TLC a trouvé un vrai défaut que les scénarios n'avaient pas couvert. On peut réduire la capacité d'une salle après une réunion passée, ce qui viole `attendeesFit`, parce que la précondition de `setCapacity` ne regarde que les réunions à venir. USE le confirme au rejeu (mesuré).

Les messages de refus de `for` et des appels imbriqués ne donnent qu'une raison, pour `for` sur un ensemble : « USE iterates in hash order ». Rien n'est écrit pour `for` sur une séquence ni pour les appels imbriqués (lu, `Ops.java:864-885`). Ces refus sont donc des choix de prototype, pas des limites mathématiques. Le refus sur les ensembles protège l'oracle, qui compare les états champ par champ (déduit).

## Les décisions prises en route

1. **Le traducteur n'a plus à rester fidèle au langage de USE 7.5.** Le fork peut étendre le langage. Cette prémisse portait le premier verdict de la journée, « abandonner le plugin ». Ce verdict est devenu « TLA+ comme maillon du pont entre modèle et code », puis la décision 2 l'a remplacé.
2. **Le TLA+ se génère depuis USE et ne se maintient jamais à la main contre le code.** Le seul lien entretenu est celui entre USE et le code. La conformité du code se vérifie en rejouant ses traces, écrites comme des appels d'opérations, dans USE lui-même (déduit). TLA+ garde un rôle : explorer toutes les suites d'opérations du modèle, et leurs chevauchements quand le modèle les déclare. La pratique habituelle va dans le même sens. On écrit une spec à la main d'après la conception, et ses pas doivent correspondre au code quand il existe (lu, skill pstack `create-formal-verification-skill`).
3. **Le pont entre le modèle et le code n'est pas l'inconnue.** Il a déjà été construit dans d'autres projets. L'inconnue est passée un temps à l'hypothèse des petites portées : l'exploration trouve-t-elle de vrais défauts avec 2 ou 3 objets par classe ? Elle a été mise au second plan quand la question est devenue celle de la notation.
4. **Le trou n'est pas dans OCL.** OCL décrit des états, pas des exécutions. Le trou est dans la partie d'UML que USE a reprise. UML décrit des classes actives et des opérations concurrentes (de mémoire), et le métamodèle de USE n'en a aucune trace (lu, recherche de « concurren » dans les sources de USE : 0 occurrence).
5. **Le découpage d'une opération en plusieurs pas est possible si l'auteur l'écrit.** Il reste impossible à deviner.

## La notation à ajouter à USE

| Ce que TLA+ demande | Ce que USE offre | Comment le noter |
|---|---|---|
| Couper un appel en entrée puis sortie | `openter` et `opexit`, emboîtés, jamais croisés (lu, `MSystem.java:470-549`) | Une annotation par opération. USE accepte déjà `@Nom(clé="valeur")` sur les opérations (lu, `USEBase.gpart:474`). |
| Couper au milieu d'un corps | Rien. La grammaire SOIL n'a pas d'annotation (lu, `Soil.gpart` : 0 occurrence) | Une instruction de découpage, donc un changement de grammaire |
| Dire quelles opérations peuvent se chevaucher | Rien dans le métamodèle (lu, recherche dans les sources : 0 occurrence) | Une annotation calquée sur UML |
| Ordonner les opérations | Les machines à états de protocole, sur des appels entiers (lu, `USEBase.gpart:497-525`) | Déjà là. Le traducteur doit les accepter. |
| L'environnement et le moment où les invariants tiennent | Un fichier de réglages hors du modèle (lu, `Settings.java`) | Des annotations dans le modèle |
| L'ordre de parcours d'un ensemble | L'ordre de hachage de Java (lu, `Ops.java:866`) | Un choix de sémantique : l'ordre est libre, et TLC essaie tous les ordres |
| La vivacité | Rien. OCL n'a aucun opérateur temporel (lu, `OCL.gpart` : 0 occurrence) | Une annotation d'équité, ou une extension temporelle d'OCL, qui existe dans la recherche (de mémoire) |
| Un état de départ | L'encodeur d'états de `tla`, que `tlaops` n'utilise pas (lu, `REPORT.md:166`) | Désigner un script USE comme état initial |

La notation la moins coûteuse pour commencer est l'annotation au niveau d'un appel entier. Elle ne change pas la grammaire, et elle suffit pour la course « vérifier puis écrire ». Le risque est de devoir changer la grammaire plus tard pour couper au milieu d'un corps (déduit).

L'endroit où le vrai code coupe une opération ne peut venir que de l'auteur ou du LLM. Le pont entre USE et le code doit le garder exact. Une annotation qui dérive en silence donnerait des « aucune erreur » sur un découpage qui n'existe plus (déduit).

## L'inconnue principale

« Fidèle » veut dire que TLC rend le même verdict que USE sur la même notation. C'est ce que vérifie l'oracle du prototype. Une nouvelle notation ne sera donc vérifiable que si le USE du fork sait aussi l'exécuter.

Aujourd'hui, `opexit` ferme toujours l'appel le plus récent (lu, `MSystem.java:470`). USE ne rejoue donc que des chevauchements emboîtés. Si une course réelle demande des appels croisés, TLC pourra la trouver, mais personne ne pourra vérifier la traduction. Il faudrait d'abord modifier l'évaluateur du fork.

## L'expérience proposée

On annote `birth` dans civstat pour le couper en entrée et sortie. On produit les deux pas en TLA+. TLC cherche la course, puis USE rejoue sa trace avec `openter` et `opexit`.

- Elle réussit si TLC trouve le doublon de nom et si USE rejoue la trace pas à pas, avec le même état et le même verdict à chaque pas.
- Elle échoue si la trace demande des appels croisés, ou si USE refuse de la rejouer.

## Ce que ce bilan ne couvre pas

- Les suites longues du prototype n'ont pas été relancées : `translator/all.sh` (27 min) et `ops-mutants.sh` (42 min).
- Les trois modèles neufs viennent d'un seul auteur. C'est un petit échantillon.
- Les affirmations sur la pratique courante de TLA+ viennent de la mémoire. La seule source lue est le README de tlaplus/Examples. Aucun des 120 exemples n'est un modèle de classes, et au moins 70 portent sur des systèmes concurrents ou répartis.
- L'hypothèse des petites portées n'a pas été testée sur des modèles USE.
- Deux défauts n'ont pas encore de ticket. Le ModelValidator ne gère pas la navigation vers un rôle redéfini, et la commande `filmstrip` du shell impose une variante qu'il ne sait pas lire.
