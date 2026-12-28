<div align="center">

<img src="docs/etincelle-hero.png" alt="Étincelle, Molotov dans un lecteur alternatif" width="720">

[![License: BSD-2-Clause](https://img.shields.io/badge/License-BSD%202--Clause-blue.svg)](LICENSE)
![Platform: Android 16](https://img.shields.io/badge/platform-Android%2016%20(API%2036)-3DDC84?logo=android&logoColor=white)
![minSdk 24](https://img.shields.io/badge/minSdk-24-orange)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-%2B%20TV-4285F4?logo=jetpackcompose&logoColor=white)
[![Downloads](https://img.shields.io/github/downloads/renaudallard/etincelle/total?label=downloads&color=success)](https://github.com/renaudallard/etincelle/releases)
[![PayPal](https://img.shields.io/badge/PayPal-Donate-blue.svg?logo=paypal&logoColor=white)](https://www.paypal.me/RenaudAllard)

</div>

**etincelle** est une application Android native pour regarder **Molotov** sur **téléphone**, **tablette**
et **Android TV**. Elle passe par le backend **Fubo** qu'utilise l'application Molotov actuelle (5.51),
reprend l'apparence de l'ancienne interface Molotov **4.27** sur un fond **noir pur** (les pixels d'un
écran OLED restent éteints), avec des **boutons en relief** qui s'enfoncent à l'appui, et lit les
contenus sur l'appareil avec le **DRM Widevine** d'AndroidX Media3.

> [!WARNING]
> Projet non officiel, sans aucune affiliation avec Molotov ni Fubo. **etincelle** n'est qu'un client
> alternatif : il n'offre aucun accès gratuit, ne partage aucun compte et ne contourne aucune
> protection.
>
> - **Aucun contournement de géo-restriction.** L'application n'embarque ni VPN, ni proxy, ni aucun
>   moyen de masquer ou de falsifier votre localisation. Le backend reste géo-restreint à l'Union
>   européenne : hors de l'UE, le service ne fonctionne pas, et etincelle ne vous aidera d'aucune
>   façon à le débloquer.
> - **Aucun accès sans compte.** Regarder Molotov exige votre propre compte payant valide avec
>   l'option **Molotov Extra** sur Fubo. L'application ne fournit aucun identifiant et ne permet
>   strictement pas de regarder Molotov sans cet abonnement.
>
> Vous restez seul responsable du respect des conditions d'utilisation de Molotov/Fubo et de la
> législation applicable.

**Sommaire** : [Fonctionnalités](#fonctionnalités) · [Captures d'écran](#captures-décran) ·
[Installation](#installation) · [Architecture du projet](#architecture-du-projet) ·
[Construction](#construction) · [Licence](#licence)

## Fonctionnalités

En bref :

- **Direct**, **guide des programmes** sur 24 heures, **recherche**, **rattrapage** et **VOD**.
- Un direct qui se **rembobine** sur toute la durée du programme, avec **Regarder depuis le début**.
- **Passer la pub** sur la plupart des chaînes, à la demande ou tout seul.
- **Enregistrements** d'un épisode ou d'une série entière.
- Diffusion vers un **Chromecast**, et **application TV** pilotée depuis le téléphone.
- **Sous-titres** et **piste audio** au choix, quand le flux en propose.
- **Profils** du compte, **chaînes favorites**, **recherche vocale**.
- **Mises à jour** depuis GitHub, automatiques si vous le souhaitez.

### Le direct

- La barre de progression épouse le **programme regardé**, du début à la fin de sa diffusion, ses
  heures affichées aux extrémités. En différé, elle suit le programme où l'on se trouve, et couvre
  toute la fenêtre de rembobinage là où le guide ne sait plus ce qui passait.
- Tant que le guide ne donne que l'heure prévue d'un programme (une heure ronde, parfois à quelques
  minutes près), il est redemandé chaque minute pendant un quart d'heure, et la barre prend l'heure
  réelle dès qu'il la connaît.
- Le bord du direct se situe en cours de route, la portion pas encore diffusée formant la fin de la
  barre ; la partie trop ancienne pour être rembobinée est tracée dans une couleur distincte.
- **Revenir au direct** apparaît dès que l'on s'éloigne du bord. Sur le téléviseur, il s'affiche avec
  les commandes du lecteur et s'atteint avec la flèche **Haut**.
- Sur le téléviseur, commandes masquées, **Gauche** et **Droite** reculent de 10 s et avancent de
  30 s, de plus en plus vite quand on les maintient. La barre et l'heure d'arrivée s'affichent le
  temps de choisir, et les appuis s'additionnent en un seul déplacement. Comme sur le Chromecast, un
  recul s'arrête au début de l'émission en cours ; un nouvel appui sur **Gauche** recule plus loin.
- Sur la fiche d'une chaîne en direct, **Regarder depuis le début** reprend le programme en cours à
  son vrai commencement, l'heure que donne le guide et non l'horaire prévu, dans la limite de la
  fenêtre de rembobinage. **Regarder le replay, sans publicité**, proposé avant lui quand ce même
  programme est aussi disponible à la demande, le lit en entier et sans les publicités de la
  diffusion, qu'un replay ne contient pas.
- Comme dans l'application officielle, une fine barre au bas de l'image de chaque programme en direct
  (onglet **Direct**, rangées *En direct* de l'accueil, des films et des séries) montre où il en est,
  et avance avec l'heure.
- **Sous-titres et piste audio** : sur le téléphone et le téléviseur, le bouton des sous-titres du
  lecteur liste ceux que le flux propose (la traduction d'un programme diffusé en version originale,
  ceux pour sourds et malentendants) et son menu des réglages les pistes audio (français, version
  originale, audiodescription), sous les noms que leur donne le lecteur. Le choix est gardé d'un
  flux à l'autre : il est refait sur chaque flux qui a une piste de même langue et de même rôle, et
  rien n'est choisi sur ceux qui n'en ont pas (les sous-titres pour malentendants ne remplacent pas
  une traduction absente) ; coupés, ou l'audio remis sur automatique, sur un flux où ils étaient
  choisis, il est oublié. Sur un Chromecast, c'est le menu du récepteur qui les propose.

### Passer la pub

En différé, dans une coupure publicitaire, ou juste avant dans un enregistrement, un bouton **Passer
la pub** mène à sa fin. Sur le téléviseur, **OK** suffit, ou, les commandes affichées, la flèche
**Droite** depuis leur dernier bouton puis **OK**.
Le réglage **Passer les publicités automatiquement**, dans **Paramètres**, le fait sans
rien demander, sauf dans une coupure où l'on est revenu en arrière, qui reste au bouton avec les
publicités où la lecture passe ensuite, à moins de dix secondes d'écart ; avancer soi-même, ou avec
le bouton, rend la main au réglage pour ce qui a commencé après l'endroit où l'on était revenu, et
revenir encore à plus de dix secondes avant ces coupures la lui rend pour tout ce qui suit ce
nouvel endroit :

| Réglage | Ce qui est passé tout seul |
|---|---|
| **Non** (par défaut) | rien : le bouton est toujours proposé |
| **Coupures signalées** | les coupures que la chaîne signale : groupes TF1 et France Télévisions exactement, groupe RMC et BFMTV d'après la forme de leurs coupures, ou d'après les publicités que le service place lui-même dans une coupure diffusée pendant qu'on regarde |
| **Signalées et presque sûres** | en plus, celles que le logo de la chaîne désigne sans doute possible, à partir de leur première publicité déjà vue ou de leurs noirs, celles trouvées par les noirs entre les publicités une fois leur fin vue sur les vignettes, par un logo de la chaîne bien appris (ou, en direct, quand le logo n'a été appris que faiblement, ou seul celui d'une émission, ou que le retour de l'émission n'a pas été vu, leurs suites de publicités que les noirs désignent à eux seuls, sur M6 toute la coupure jusqu'à sa dernière publicité quand ils en désignent une, et ce que l'une de ces chaînes a déjà diffusé dans ses coupures, sur M6 avec les bandes-annonces marquées qui le suivent) : sur Paris Première et M6, en direct sur Gulli, Canal J, TIJI, AB 1 et Automoto, et dans les enregistrements de T18 (en direct sur M6 et Gulli, jusqu'au dernier noir qui y termine une publicité seulement, puis sur M6 jusqu'à la fin de ses bandes-annonces qui portent sa marque, ou jusqu'aux écrans de la chaîne reconnus après lui, et jamais d'après le logo seul ; en direct sur ces sept chaînes, une coupure placée par ses noirs commence et finit aussi aux écrans de la chaîne appris des coupures précédentes) ; en direct sur W9, 6ter, CSTAR, L'Équipe et T18, et dans les coupures de Paris Première, M6 et Gulli que seul le logo devine, les publicités déjà vues sur Paris Première, M6, Gulli, Canal J, TIJI, AB 1 ou Automoto ; et, en direct sur TF1, TMC, TFX, TF1 Séries Films et LCI, la suite d'une coupure signalée, publicités et bandes-annonces de la chaîne, jusqu'à 24 s avant le retour de son logo ou la première ligne de sous-titres tapée en direct |
| **Toutes** | en plus, toutes celles que le bouton propose, dès leur début et là où il mène : une estimation peut couper la fin ou le début d'une émission (avec les autres réglages, une coupure devinée par le logo n'est passée qu'une fois commencée depuis 12 s et à partir de sa première publicité déjà vue ou de son deuxième noir, la fin de l'émission pouvant encore s'y trouver) |

Les coupures sont trouvées de quatre façons :

- **Signalées dans le flux** (groupes TF1 et France Télévisions, LCI) : exactes, mais seulement pour
  les publicités que le service y met. En direct sur TF1, TMC, TFX, TF1 Séries Films et LCI, les
  publicités, bandes-annonces et parrainages de la chaîne qui suivent (de 10 s à 8 minutes) sont lus
  sur les vignettes, autour de la fin de chaque coupure seulement : la coupure va alors jusqu'à 24 s
  avant le retour du logo de la chaîne, l'émission pouvant revenir sous un bandeau de son titre qui le
  cache jusqu'à 16 s, et cette suite n'est passée sans le demander qu'avec **Signalées et presque
  sûres** ou **Toutes** (sur un Chromecast, le récepteur la propose avec la coupure). Les sous-titres
  y sont lus aussi : une émission en direct, comme un journal, est sous-titrée au fil de la parole, ses
  lignes s'allongeant mot à mot, et la coupure s'arrête 24 s avant la première de ces lignes quand
  elle vient avant le retour du logo (le 13 heures de TF1 s'ouvre 40 s sans logo) ; là où les
  sous-titres n'ont pu être lus, cette suite n'est pas proposée ; ni, sur le téléphone et le
  téléviseur, quand l'émission est revenue dès la fin signalée sous un logo trop pâle pour être vu :
  dans la minute qui suit, ou jusqu'où la suite irait, vingt secondes au moins, les sous-titres d'un
  dialogue (27 lignes par minute ou plus) et le logo lu
  à 0,4 de sa part habituelle ou plus dans deux vignettes sur cinq (un téléfilm de l'après-midi sur
  TF1, aux images claires : la suite allait jusqu'à 76 s dans le film). Rien d'autre n'est proposé sur ces chaînes, ni cette suite sur France 2, 3 et 5, qui
  montrent leur numéro après une coupure, parfois plusieurs minutes, à la place de leur logo.
- **Forme du flux** (groupe RMC, BFMTV, longues coupures de la nuit et coupures d'un seul bloc du
  matin comprises) : exactes.
- **Noirs entre les publicités** (M6, Gulli, Canal J, TIJI, Paris Première, Automoto, Toute
  l'Histoire, AB 1) : l'image est chiffrée, mais pas la taille de chaque image, et la demi-seconde
  de noir entre deux publicités s'y lit, dans trois qualités de la vidéo. Elles sont lues sur huit
  minutes avant la position au départ, après une coupure passée et après un saut hors de ce que le
  lecteur a déjà téléchargé, puis seulement là où la vidéo qu'il télécharge montre des noirs, une à
  deux minutes avant : trois fois moins de données. Un noir que coupe la limite entre deux segments
  n'est compté dans aucun des deux : le second s'ouvre sur une image clé, celle du noir lui-même,
  trop lourde pour un noir, et ni le morceau d'avant ni celui d'après ne fait un noir seul. Sur M6,
  Gulli, Paris Première, AB 1, Automoto et Toute l'Histoire, où ces noirs ont été regardés sur les
  vignettes, les deux morceaux sont réunis, sur un Chromecast aussi, quand, avec cette image, ils
  font un noir (du 4 au 11 décembre 2026, sur 190 heures de M6, Gulli et Paris Première à la plus
  petite qualité seule, un noir sur neuf de plus, qui change ce que 110 coupures passent sans le
  demander : 2,8 heures de plus pour la plupart, toujours dans les publicités ou les cartons de la
  chaîne d'après les vignettes, et 4,3 minutes de moins pour 4 d'entre elles ; les 22 et 23 décembre,
  sur 26 heures de chacune des trois autres, un noir sur dix de plus et neuf coupures de plus, sept
  sur AB 1). Canal J et TIJI n'en ont presque pas. La coupure va du deuxième noir à
  l'avant-dernier, ou, sur le téléphone et le téléviseur, quand la durée d'une publicité (un
  multiple de 5 s, 30 s au plus, plus le noir, ou de deux) ne sépare pas ses deux premiers noirs, du
  premier noir suivant qu'une telle durée suit, et c'est lui qui est appelé son deuxième noir plus
  bas : le générique de fin d'une émission sur fond noir se lit comme des noirs (du 1er au 11
  décembre 2026, 26 coupures sur 1412 commençaient ainsi dans le générique, de 5 à 42 s avant sa
  fin, surtout sur Canal J et Automoto ; 45 commencent désormais plus tard, de 45 s en général, le
  carton et les bandes-annonces de la chaîne après le générique restant au bouton, et deux
  commencent encore dans un générique dont les cartons se suivent à la durée d'une publicité) ; des
  noirs dont aucun n'est suivi d'une telle durée ne font pas une coupure. Passée avec le bouton,
  elle va jusqu'où mène celle du logo qui l'entoure, si c'est plus loin (carton de la chaîne,
  bandes-annonces et parrainage après la dernière publicité). Sur Paris Première, M6,
  Gulli, Canal J, TIJI, AB 1 et Automoto, elle s'arrête deux vignettes (8 s) avant le retour de
  l'émission d'après les vignettes, une émission pouvant commencer avant que son logo se montre, et
  seulement d'après le logo de la chaîne, celui d'une émission pouvant revenir bien après elle ;
  avec **Signalées et presque sûres**, elle n'est passée sans le demander qu'une fois ce retour vu,
  les noirs continuant parfois dans l'émission, et par un logo de la chaîne appris assez nettement :
  un logo appris trop faiblement peut sembler absent alors qu'il est à l'image. Sur Gulli,
  le logo ne se lit pas sur l'ouverture claire d'un
  dessin animé, et les vignettes voient l'émission revenir de 20 à 40 s trop tard (les 9 et 10
  décembre 2026, deux coupures sur 32 arrivaient 32 et 8 s dans un générique) ; sur M6, la météo
  passe sans le logo, qui ne revient qu'avec le journal cinq minutes plus tard (le 10 décembre 2026,
  la coupure qui la précède arrivait 13 s dans le bulletin, une étiquette de ses cartes prise pour
  le logo). Sur ces deux chaînes, en direct sur le téléphone et le téléviseur, la coupure n'est
  passée sans le demander que jusqu'à son dernier noir qui termine une publicité d'après sa durée (la
  durée d'une publicité, ou de deux, après le noir précédent), pas plus loin que le retour de
  l'émission d'après les vignettes. Ce qui suit, le plus souvent la dernière publicité, le carton et
  le jingle de la chaîne (18 s en général sur Gulli, un dixième de ce qui était passé ; 84 s sur M6
  jusqu'à l'émission, avec ses bandes-annonces, plus du quart), reste proposé par le
  bouton jusqu'à deux vignettes avant ce retour, là où il mène depuis toute la coupure, sauf ce qui y
  a déjà été diffusé, passé sans le demander, et n'est plus retenu pour être reconnu ; une autre
  coupure placée avant ce retour est passée aussi, que les vignettes aient gardé la première ou l'aient
  écartée, mais à partir du premier de ses noirs
  que la durée d'une publicité sépare de celui d'avant et de celui d'après, comme ce que ses noirs
  désignent à eux seuls quand elle n'est pas placée (sur M6 avant l'émission du soir, le logo reste
  absent d'un bloc de publicités à l'autre, et des fondus du programme sans logo entre les deux
  peuvent passer pour ses premiers noirs) ; sans noir de ce genre, elle est proposée en entier, et
  aucune coupure devinée par le logo seul n'y est passée sans le demander. Les écrans de la chaîne
  reconnus après son dernier noir la prolongent (voir plus
  bas). Sur M6, la coupure se poursuit ensuite sur les bandes-annonces de la chaîne,
  qui portent sa marque (« M6 » ou « M6 | M6+ » en blanc, à gauche de l'image à mi-hauteur) : quand
  une vignette la montre dans la minute qui suit cette dernière publicité, la coupure va jusqu'à la
  dernière vignette qui la porte, 16 s au plus après la précédente (deux vignettes sur cinq d'une
  bande-annonce la montrent), jamais au-delà du retour de l'émission d'après les vignettes, et ce
  passage est retenu pour être reconnu. Du 8 au 11 décembre 2026, 38 des 88 coupures de M6 se
  prolongeaient ainsi, sur 22 % de ce qui suivait leur dernière publicité, la plus proche de
  l'émission s'arrêtant 19 s avant elle ; la marque n'était lue sur aucune des 1 453 vignettes de
  publicités, d'émissions, de parrainages et de météo regardées, et les bandes-annonces qui suivent
  la météo ou un programme court parrainé commençaient 88 s ou plus après une telle suite. De même
  après un passage déjà diffusé et reconnu (voir plus bas), assez long pour être passé à lui seul :
  quand une vignette montre la marque dans les 20 s qui suivent sa fin (quatre secondes avant celle
  de ce qui est reconnu), il se poursuit jusqu'à la dernière vignette qui la porte. Rien d'autre que
  ces vignettes ne borne cette suite, pas même le retour du logo, lu trop souvent sur le coin d'une
  publicité ou d'une bande-annonce, et elle n'est pas retenue pour être reconnue ; rien ne dit non
  plus ce qui passe entre le passage reconnu et la première vignette marquée. Les 10
  et 11 décembre 2026, deux suites de bandes-annonces commencées plus d'une minute après la
  dernière publicité de leur coupure suivaient un tel passage, de 2 et 19 s (des publicités et le
  carton de la chaîne entre les deux pour la seconde), et s'arrêtaient 35 et 67 s avant l'émission ;
  sur les 58 coupures du 9 au 11 décembre, l'émission ne s'est trouvée qu'une fois entre un passage
  reconnu et la vignette marquée suivante, à 73 s l'un de l'autre. En direct,
  sur le téléphone et le téléviseur, une coupure de ces chaînes placée d'après les vignettes par un
  logo appris nettement commence dès son premier noir quand le deuxième le suit à la durée d'une
  publicité (un multiple de 5 s, 30 s au plus, plus le noir, ou de deux), ou d'un carton de la
  chaîne puis d'une publicité, et que toutes les vignettes de dix secondes
  avant le premier noir (une vignette montre ce qui passe jusqu'à dix secondes après son heure)
  jusqu'au deuxième, sans qu'il en manque une, sont sans le logo de la chaîne : ce qui passe entre
  deux noirs sans logo, après autant sans lui, est une publicité, comme plus loin dans la coupure
  (340 des 772 coupures de cinq jours par la durée d'une publicité, avant que le carton ne compte,
  vingt secondes plus tôt en général ; sinon, avant le deuxième
  noir, la fin d'une émission ou son générique peuvent passer pour le début). Un carton de la chaîne
  durant un nombre entier de secondes, l'écart est alors celui d'une publicité et d'une à quatre
  secondes de plus (sur Gulli en décembre 2026, son carton « pub » et une publicité font 21,48 ou
  22,48 s). Les publicités durant des multiples de 5 s, cela vaut pour tout écart d'un nombre entier
  de secondes et d'un noir, de 6,5 à 34,5 s, qui n'est pas celui d'une publicité : un carton plus
  long et une publicité plus courte s'y lisent pareil, de même qu'un générique sans le logo coupé
  d'un noir, que les vignettes ne distinguent que si l'une d'elles, de dix secondes avant le premier
  noir jusqu'au deuxième, montre le logo. Du 1er au 11 décembre 2026, 47 des 171 coupures
  de ces sept chaînes dont les deux premiers noirs n'étaient pas à la durée d'une publicité
  commencent ainsi plus tôt, 17 minutes en tout, toutes sur le carton de la chaîne ou des
  publicités ; rejoué avec le code de l'application sur tous les noirs de ces jours, cela donne 44
  de ces débuts, et 2 parmi les 189 coupures placées là où le logo s'absente, tous dans les
  publicités. Ni le départ du logo ni les écrans de la
  chaîne ne les font alors commencer avant leur premier noir : ce qui le précède peut être la fin de
  l'émission, le générique sans le logo ; seul ce qui a déjà été diffusé le peut, comme pour toute
  coupure (voir plus bas). Elle commence aussi
  entre ses deux premiers noirs quand certaines de ces vignettes ont le logo : les premières, à la
  suite, sont l'émission, et la coupure commence dix secondes après la dernière d'entre elles,
  au premier noir au plus tôt ; après elles, moins de la moitié des vignettes jusqu'au deuxième noir
  peuvent l'avoir, la marque d'un annonceur dans son coin, les autres étant sans lui. Avant que le
  carton ne compte, des 442 coupures d'une semaine de décembre 2026 qui commençaient au deuxième
  noir pour une vignette avec le logo, toutes avaient entre leurs deux premiers noirs des
  publicités, des bandes-annonces ou un habillage de la chaîne, sauf une, le générique de fin d'un
  dessin animé avec le logo de la chaîne sur chaque vignette ; 342 commencent ainsi plus tôt, près
  de deux heures par semaine. Quand toutes ces vignettes sont sans le logo, elle commence plus tôt
  encore si le logo de la chaîne, vu sur quatre au moins des six vignettes d'avant, est parti 45 s
  au plus avant ce premier noir, le temps du carton de la chaîne et d'une publicité seulement, comme
  au milieu d'une émission : trois vignettes après son départ, plus dix secondes, car les dernières
  secondes d'une émission ou son générique peuvent passer sans le logo (311 des 1 280 coupures d'une
  semaine de décembre 2026 sur ces sept chaînes, de 6 à 15 s plus tôt selon la chaîne). Elle apprend
  aussi ce que la chaîne montre autour de ses coupures : la loi impose de séparer la publicité de
  l'émission, avant comme après, par des écrans reconnaissables (décret n° 92-280, article 14), un
  carton ou un jingle que la chaîne change avec la saison, entourés de publicités et de bandes-annonces
  qui reviennent d'une coupure à l'autre. Pour chaque coupure placée, l'appareil garde une mosaïque
  grise de 30 sur 15 des vignettes sans logo juste avant son premier noir, sauf si elle ne commence
  qu'après le deuxième, et juste après son dernier (les cent dernières coupures, un mois au plus). Une
  vignette pareille à celles de deux autres
  coupures est l'un de ces écrans : la coupure commence dix secondes après la vignette qui suit le
  premier de ces écrans avant son premier noir, même quand une publicité entre ses deux premiers noirs
  porte une marque dans le coin du logo, et, placée sûrement, elle finit une seconde après la vignette
  qui précède le dernier de ces écrans après son dernier noir, jamais au-delà d'une vignette avec le
  logo. Une vignette d'écart de chaque côté, car l'écran reconnu peut être la dernière image d'un
  générique de fin ou la première d'une ouverture, les mêmes chaque jour. Sur une semaine de décembre
  2026 sur ces sept chaînes, chaque coupure apprise à sa fin, 316 des 1 280 coupures commençaient
  ainsi plus tôt (de 8 à 27 s selon la chaîne, près de deux heures en tout) et 293 finissaient plus
  tard (sur Gulli et M6, au-delà de leur dernière publicité, 25 et 21 s en général ; ailleurs 5 s) ;
  des 356 débuts et 323 fins regardés, aucun n'était dans une émission, sauf deux débuts sur la
  dernière image d'un générique de dessin animé de TIJI, d'où la vignette d'écart. Et une coupure
  ne commence pas sur un écran que la vignette suivante répète, comme un carton de fin de générique
  tenu quelques secondes, mais au dernier, ce qui écartait 6 des 316 débuts de la semaine ; elle ne
  finit pas non plus sur un écran que la vignette précédente répète, comme le carton d'une ouverture,
  mais au premier (une fin de moins sur 293), ni jamais au-delà d'un plan fixe de l'émission avant le
  retour de son logo, et les écrans ne s'apprennent pas sur ce plan. Avant le premier noir, la
  recherche de ces écrans passe aussi une vignette lue avec le logo entre deux qui en sont sans,
  comme celle d'une publicité que la lecture du logo confond avec lui ; cette vignette n'est jamais
  un écran et ne s'apprend pas (99 coupures de plus de la semaine commençaient ainsi plus tôt,
  40 minutes en tout, toutes dans les publicités, sur le carton de la chaîne ou une
  bande-annonce, et, par les écrans appris plus loin, 12 finissaient plus tard, près de
  2 minutes en tout, toutes avant l'émission). Ces chiffres
  supposent toutes les coupures vues : l'appareil n'apprend que de celles qu'il lit, et il lui faut
  plusieurs coupures d'une chaîne pour en reconnaître les écrans. Quand seul
  le logo d'une émission a pu être appris, comme sur M6 dont le logo en filigrane se perd sur un plateau
  clair, ou celui de la chaîne trop faiblement, ou tant que le retour de l'émission n'a pas été vu,
  la coupure reste proposée par le bouton, et seules ses suites de publicités que les noirs
  désignent à eux seuls (trois au moins d'affilée, chacune à la durée d'une publicité de la précédente,
  de la deuxième de la suite à la dernière) sont passées sans le demander, d'un seul tenant avec ce
  qui y a déjà été diffusé (plus bas), chacune tant que toutes ses vignettes ont pu être
  lues et que ce logo ne s'y montre pas, ni dans les 32 s autour, plus de 32 s d'affilée (un court
  programme entre les publicités et le retour de l'émission ne retire rien aux publicités qui le
  précèdent) : ce qui sépare deux suites, qu'un logo d'émission ne
  distingue pas d'une autre émission, n'est passé avec elles que s'il dure 30 s au plus et se trouve
  entre le deuxième noir de la coupure et son avant-dernier (un court programme peut séparer deux
  écrans de publicités) ; plus long ou hors de ces noirs, il est laissé, comme les bandes-annonces de
  la chaîne après la dernière publicité : le bouton, toujours proposé là, les passe comme pour toute
  coupure devinée, jusqu'à une demi-minute avant le retour de ce logo. Sur M6, en direct sur le
  téléphone et le téléviseur, une telle coupure où les noirs désignent une de ces suites est passée
  d'un seul tenant, de son deuxième noir au dernier noir qui y termine une publicité, puis sur ses
  bandes-annonces marquées comme plus haut, tant que ses vignettes se lisent de même sur tout ce passage : du 1er au 11 décembre 2026, sur les 99 coupures
  de M6 lues par le logo d'une émission (37 sur 88 du 8 au 11, Ça peut vous arriver, Patron Incognito,
  Le Meilleur Pâtissier), ce qui séparait ces suites n'était que publicités et cartons de la chaîne,
  une fois 48 s de ses bandes-annonces, jamais l'émission, et aucune des 181 coupures placées par le
  logo de M6, prises ainsi sans lui, ne commençait avant ses publicités (une finissait sur le noir qui
  précède la première image de l'émission).
  Pour trouver ce retour, une vignette où le logo
  se voit à peine (0,4 de sa part habituelle) compte comme l'émission, comme au générique en noir et
  blanc d'un documentaire, et une ou deux vignettes sans logo ne comptent pas quand il se montre juste
  avant, ou se voit à peine dans les deux d'avant, le tout en 16 s, comme au début d'un film sur un
  mur blanc, ni trois quand la vignette d'avant le montre aussi nettement que l'émission, comme au
  générique d'un dessin animé où il clignote. Sur le téléphone et le téléviseur, un plan fixe qui touche ce retour (de quatre à quinze
  vignettes d'affilée, à 5 s au plus l'une de l'autre (aucune vignette manquante en direct), sans le logo mais où son coin se lit pareil, à 0,02 près de l'une à la suivante et à 0,1 ou plus pour
  la première, trois autres vignettes au plus entre la dernière et le retour, toutes lues) est pris
  pour le début de l'émission, comme l'introduction d'un présentateur en plateau où le logo est
  dessiné autrement : la coupure s'arrête avant lui, et avant ce qui montre le logo juste avant lui,
  quitte à laisser de la publicité, seize secondes ou plus, quand ce plan en était une. Si le logo s'y montre plus de 32 s
  d'affilée, ce n'est pas une coupure : les noirs ont réuni deux blocs de publicités autour d'un
  morceau d'émission,
  comme une météo, sauf, en direct, quand ce sont des publicités qui portent une marque au coin du
  logo : les noirs qui les entourent, dont un au moins parmi elles, sont alors ceux de publicités,
  chacun à un multiple de 5 s, 30 s au plus, plus le noir lui-même, du précédent, ou à deux fois
  cela quand un noir entre deux publicités n'a pas été trouvé (un fondu ou une image figée de
  l'émission tombe n'importe où), et le logo manque ensuite pendant une minute ou plus, avec au
  moins deux noirs ; ni si l'émission y revient dès son deuxième noir. En direct, quand le logo ne
  s'y montre aussi longtemps qu'après son dernier noir (une émission où il se voit trop peu pour
  que le retour y soit trouvé, comme une météo sur M6, ce retour n'étant vu que huit minutes après
  la dernière publicité), la coupure est gardée sans être placée : le bouton la propose, et seules
  ses suites de publicités, vérifiées comme sous le logo d'une émission, sont passées sans le
  demander. Le logo de la chaîne peut aussi se perdre sur des images claires alors que celui de
  l'émission y reste (sur M6, dont le logo est translucide, environ 200 fois en 178 heures de
  décembre 2026, de 36 s à plus de trois minutes ; les 14 regardées étaient toutes dans une
  émission) : en direct, sur le téléphone et le téléviseur, ce que ce dernier couvre plus de 32 s
  d'affilée n'est donc pas passé sans le demander d'après les vignettes et les noirs, et la coupure
  ne commence pas avant son premier noir tant qu'il est là, même perdu sur une ou deux vignettes de
  suite, ni avant le deuxième s'il y est encore après ; le bouton, lui, la passe en entier.
  En direct, une coupure dont les
  vignettes gardent le logo plus de 24 s après son deuxième noir n'est tenue pour presque sûre que si
  ses noirs, du premier à celui qui suit ces vignettes, trois au moins, sont chacun à la durée d'une
  publicité du précédent : des publicités qui ouvrent la coupure avec une marque au coin du logo, et
  non l'émission qui continue. En direct sur ces sept chaînes, là où le logo de la chaîne, vu juste avant,
  disparaît de 90 s à 20 minutes (une ou deux vignettes où il se montre, ou qui n'ont pu être lues,
  ne l'interrompent pas)
  autour d'au moins quatre noirs à moins de trois minutes l'un de l'autre, trop peu ou trop espacés
  pour une coupure seuls, c'en est une aussi, mais seulement une fois placée d'après les vignettes ;
  seuls comptent les noirs entre la dernière vignette avec le logo et 20 s après la dernière sans lui, le
  générique de fin d'une émission sur fond noir pouvant en avoir juste avant les publicités. Sur Toute l'Histoire, dont les documentaires s'ouvrent sur un logo caché par une animation,
  rien ne vérifie encore où la coupure finit : elle n'est proposée que par le bouton, ou passée sans le
  demander avec **Toutes**, sauf dans une coupure que le logo désigne sans doute possible, passée à
  partir de son deuxième noir jusque là où celle du logo s'arrête.
  Sur ces chaînes, l'application retient aussi ce que la chaîne diffuse dans ses coupures : pour chaque
  coupure que le logo de la chaîne a placée sans doute possible, la taille de ses images, lue dans
  l'en-tête des segments de la plus petite qualité (4 ko par segment, environ 400 ko par coupure, un
  peu plus autour de celles qui ne sont pas placées, une fois quelque chose retenu), du deuxième noir,
  ou de là où elle commence si c'est plus loin, à la fin placée ; revue et placée de plus tôt, dans
  l'émission, comme cela arrive une fois la coupure d'avant oubliée, elle garde le début déjà retenu,
  et seule sa fin peut être repoussée. Une publicité, une bande-annonce ou un carton de la chaîne rediffusés
  donnent des images dont la taille monte et descend de la même façon, ce qu'une émission ne fait
  jamais deux fois : neuf secondes de suite semblables à un passage retenu, au même décalage, et
  d'images de tailles proches en moyenne (à 5/16 de logarithme près, environ 37 % : une scène
  d'émission peut monter et descendre comme une publicité, rarement avec des images de la même
  taille ; sur une journée de W9, 6ter et TF1, cela écarte les 24 scènes d'émissions qui
  ressemblaient ainsi à une publicité, pour un point au plus de la part reconnue des coupures, là
  comme sur les chaînes à noirs, sauf AB 1 : cinq points, sur trois coupures), désignent une
  rediffusion, sur cette chaîne ou une autre : les mêmes publicités passent sur plusieurs
  chaînes et donnent les mêmes tailles d'images (celles de M6 reconnaissent 74 % des coupures de
  Paris Première, 69 % de celles d'AB 1 et 68 % de celles d'Automoto, sans rien des émissions).
  Dans une coupure que les vignettes n'ont pas placée, ou pas encore (seul le logo
  d'une émission appris, ou celui de la chaîne trop faiblement) et autour d'elle, d'une minute avant son premier noir
  à trois minutes après son dernier, ce qui a déjà été diffusé est passé sans le demander avec
  **Signalées et presque sûres** : quatre secondes à l'intérieur de chaque bord que rien de sûr ne
  touche, deux passages séparés de trois secondes au plus n'en faisant qu'un (rejoué sur huit
  séances de M6 et de Gulli en décembre 2026, 110 coupures, trois secondes au lieu de deux passent
  55 s de publicité de plus et 8 s de bandes-annonces de la chaîne, sur 7 coupures, et rien des
  émissions), ou de 30 s au plus entre le deuxième noir de la coupure et son avant-dernier, sans
  sortir de là où ses vignettes la placent (sur M6, à deux secondes près, une après-midi et une
  soirée de coupures non placées passent ainsi en 40 fois au lieu de 60), de dix secondes au moins,
  et tant qu'il en reste cinq à passer. Devant une coupure placée sans doute possible, ce qui
  précède son début, depuis une minute avant son premier noir, est lu de même (70 à 100 ko de
  plus en général) : ce qui y a déjà été diffusé, à
  un autre moment que cette coupure, et touche la coupure, à trois secondes près, en fait partie,
  qui commence alors là, quatre secondes à l'intérieur du passage et jamais plus de 45 s avant le
  premier noir (sur M6, à deux secondes près, 21 coupures sur 41 commençaient ainsi 25 s plus tôt en
  général, jusqu'à 41 s) ; ce qui y est reconnu sans la toucher est passé comme ailleurs
  (publicités, carton « publicité », bandes-annonces de la chaîne). Les trois minutes qui suivent sa
  fin placée sont lues de même (190 ko de plus environ) : ce qui y a déjà été diffusé et la touche,
  à trois secondes près, la prolonge, quand le logo a semblé revenir trop tôt (sur M6, à deux
  secondes près, 6 coupures sur 48 continuaient ainsi de 29 à 114 s, toujours des publicités ou des
  bandes-annonces de la chaîne). Ce qui est retenu l'est par chaîne, sur l'appareil, mais comparé
  pour toutes ces chaînes, 250 000 valeurs au plus en tout, celles de la chaîne regardée d'abord
  puis les plus récentes des autres, et ne sert que trois jours (le fichier d'une chaîne qui n'a
  rien appris depuis trois jours est supprimé à la lecture suivante, en différé, d'une de ces
  chaînes, ou de W9, 6ter, CSTAR, L'Équipe et T18 avec **Signalées et presque sûres** ou
  **Toutes**), jamais comparé à la diffusion même de la coupure : cela sert dès les premières
  coupures regardées sur l'une de ces chaînes, et de plus en plus ensuite. Sur W9, 6ter, CSTAR,
  L'Équipe et T18, qui n'ont pas de noirs entre leurs publicités en direct mais diffusent beaucoup
  des mêmes, ce que l'appareil a retenu de celles-ci est cherché de même autour des coupures
  devinées par le logo, d'une minute avant son départ à une minute après son retour (seulement avant
  son départ et autour de son retour avec **Toutes**, qui les passe en entier) : ce qui y a déjà été
  diffusé est passé sans le demander avec **Signalées et presque sûres**, morceau par morceau, ou,
  dans une coupure que le logo désigne sans doute possible, jusqu'à sa fin à partir de sa première
  publicité déjà vue, et avec **Toutes** autour des coupures que ce réglage passe déjà en entier ;
  rien n'en est lu avec les autres réglages, ni sur un Chromecast. La comparaison se poursuit
  presque sans pause tant qu'il en reste devant la lecture, pour finir avant qu'elle y arrive, et
  sur ces cinq chaînes, comme sur les trois ci-dessous, la coupure est alors cherchée
  cinq minutes devant la lecture au lieu d'une minute et demie. Au mieux, comparé à plus de cent coupures
  de ces chaînes sur une journée de décembre 2026, 36 à 77 % du temps des coupures de W9 et 6ter, 59 à
  77 % l'après-midi et le soir ; comparé à trois jours de leurs coupures, un soir de décembre 2026,
  52 % sur CSTAR et 46 % sur L'Équipe ; sur T18, en 45 heures du 9 au 11 décembre 2026, 13 à 20 % du temps de ses 50 coupures (188 minutes), dans 38 à 47 d'entre elles, d'après ce que Paris Première, M6 et Gulli avaient retenu ; et rien de leurs émissions que la taille des images n'écarte
  (RMC Story, à 12 %, n'en est pas : la forme de son flux donne déjà ses coupures) ; sur un
  téléphone qui en retenait une trentaine, sept morceaux en trois coupures de W9, deux minutes environ,
  tous des publicités ou des bandes-annonces. De même sur Paris Première, M6 et Gulli, dont
  certaines coupures ont trop peu de noirs pour que ceux-ci en fassent une, et où rien n'était
  alors cherché : en 49 heures de chacune, du 9 au 11 décembre 2026, 10, 13 et 8 coupures de
  publicités que seul le logo devinait (43, 54 et 37 minutes), dont 37, 29 et 56 % du temps avait
  déjà été diffusé d'après ce que la chaîne seule avait retenu, et rien dans une émission (hors
  coupure, seulement des publicités et des bandes-annonces de la chaîne). Sur M6 et Gulli, où une
  coupure devinée par le logo n'est jamais presque sûre, seuls ces morceaux sont passés.
- **Logo de la chaîne**, dans les vignettes que le service garde de chaque chaîne (les autres chaînes,
  sauf Arte, qui n'a pas de publicité, et les chaînes de cinéma OCS et CINE+, dont les films n'ont ni
  publicité ni logo : une scène sombre ou le générique de fin y passerait pour une coupure, et rien
  n'est cherché dans leurs enregistrements non plus) : une estimation, proposée dès le départ du logo, ou dès le
  premier noir entre les publicités quand ils sont connus (un parrainage et des bandes-annonces
  viennent souvent avant), qui s'arrête une demi-minute avant le retour du logo, 24 secondes pour une
  coupure presque sûre, qu'un logo appris trop faiblement ne donne pas. Une chaîne change de logo au fil
  de la journée et des fêtes (six sur Gulli en décembre 2026 : UP le matin, un flocon de Noël, MIDI, un
  encart pour le film du soir à côté, GOOD, PRIME la nuit ; celui des 40 ans sur Paris Première) :
  chaque logo de la chaîne appris est gardé sur l'appareil, seize au plus par chaîne, un mois au plus
  sans être revu, pour lire les vignettes où aucun ne ressort, comme au passage de l'un à l'autre (en
  une semaine, sans eux, 17 des 234 coupures de Gulli et 10 des 282 de M6 n'avaient de logo à l'un de
  leurs bords, et ne pouvaient être placées d'après les vignettes). Une coupure presque sûre n'est
  passée sans le demander qu'à partir de sa première publicité déjà vue (W9, 6ter, CSTAR, L'Équipe,
  T18, Paris Première) ou de son deuxième noir (chaînes à noirs, s'il ne vient pas avant le départ du
  logo : la fin de l'émission peut en avoir ; placée après une autre coupure, du noir où elle
  commence, plus loin), et jusque-là seulement proposée par le bouton : un
  bandeau montré à côté du logo et appris avec lui peut être retiré avant la coupure, l'émission
  continuant (sur 6ter le 8 décembre 2026, neuf coupures ainsi devinées étaient passées de 19 à 48 s
  avant la fin de l'émission). Si elle s'arrête au milieu des
  publicités entre les noirs, elle ne va plus
  loin que sur Paris Première, M6, Gulli, Canal J, TIJI, AB 1 et Automoto, une fois ces noirs placés d'après les
  vignettes, et alors jusqu'à deux vignettes avant le retour de l'émission : ailleurs, la fin des noirs
  peut tomber dans l'émission. Mieux vaut voir les dernières publicités que perdre le début de l'émission.

Au direct, il n'y a nulle part où sauter. Dans un **enregistrement**, les coupures sont cherchées à
l'ouverture d'après ses vignettes (pour un enregistrement ancien qui n'en a pas dans son flux, d'après
les planches de vignettes que le service en garde, plus espacées : une coupure qu'elles devinent
commence huit secondes après la première sans le logo, et pas avant que les sous-titres s'arrêtent, et
finit d'autant plus tôt) et ses sous-titres (sur TF1, TMC, TFX et TF1 Séries Films, qui sous-titrent des
publicités, une coupure finit avec le logo quand les sous-titres reviennent bien avant lui sans que rien
ne ressemble à l'émission d'ici là), et d'après les noirs entre les publicités sur les
chaînes qui en mettent : une coupure ainsi trouvée à l'intérieur d'une coupure des vignettes ou des
sous-titres compte, mais n'est proposée que par le bouton (ou passée sans le demander avec
**Toutes**), rien n'y vérifiant où elle finit ; si celle des vignettes est presque sûre, elle est
passée sans le demander à partir du deuxième noir, jusque là où celle des vignettes s'arrête. Dans
l'enregistrement d'une chaîne sans noirs entre ses publicités, une coupure devinée n'est donc que
proposée par le bouton. Sur
Paris Première, M6 et T18, une coupure trouvée dans les noirs est sûre et compte dès
que le logo manque à au moins un quart de ses vignettes sans s'y montrer plus de 32 s d'affilée,
même sans coupure des vignettes autour, et elle va de là où l'émission s'arrête à là où elle
reprend : le bouton apparaît sur le carton
« Publicité » et le saut s'arrête sur celui qui annonce le retour de l'émission. Le logo peut partir
avant la fin de l'émission (M6 retire une cinquantaine de secondes avant ses publicités le bandeau
qu'il y porte) : la coupure ne commence donc que là où ni lui ni celui de l'émission ne se voient plus
jusqu'au premier noir, et à ce noir si l'un d'eux se voit encore juste avant, si aucun ne se voyait
dans les 90 secondes d'avant (sur M6, « Scènes de ménages » au petit matin ou « Ça peut vous arriver »
passent sans qu'on y lise l'un ou l'autre), ou si celui de la chaîne est resté seul plus de 32 s
d'affilée depuis qu'ils ne sont plus là tous les deux (un film après une émission qui a son logo) ; au
deuxième noir quand la durée d'une publicité ne les sépare pas, le premier pouvant être un fondu ; si
l'un d'eux reste après ce noir, qui est alors dans l'émission, elle ne commence qu'une fois ce logo
parti. Les publicités d'avant se voient donc jusqu'à la dernière qui porte une marque dans un de ces
coins (du 1er au 11 décembre 2026, 40 s au plus dans la moitié des coupures de M6, 18 s sur Paris
Première ; 64 coupures de M6 sur 125 commençaient sinon dans l'émission). Le bouton, lui, vient plus
tôt : dès que le logo de la chaîne s'en va, ou, si lui ou celui de l'émission se revoit avant le
premier noir, sur deux vignettes de suite dans les 12 secondes ou plus de 32 s d'affilée, après
cela ; mais seulement avec la coupure quand ce serait avant la fin d'une autre, trouvée par ses noirs
ou non (sur M6, la météo passe souvent entre les deux), ou plus de six minutes avant le premier noir,
une émission qui ne montre aucun logo pouvant alors les séparer, ou quand un logo se voit ensuite
nettement plus de 32 s d'affilée avant qu'elle ne commence. Sur 305 coupures de M6 et de Paris
Première dont la fin de l'émission a été lue à l'œil, il vient plus de 30 s trop tard à 26 au lieu de
153, et plus de 16 s trop tôt à 4, toutes sur M6 (72 s au plus). Seul le bouton est avancé : rien
n'est passé plus tôt sans le demander, même avec **Toutes**. Quand
le logo se voit mal, comme souvent sur M6, la coupure ne commence qu'au deuxième noir et le saut
s'arrête deux vignettes plus tôt ; le bouton vient alors aussi dès que ce logo s'en va, mais, quand
seul celui de l'émission se lit, seulement avec la coupure si c'est plus d'une minute et demie avant
le premier noir, car il peut partir bien avant la fin de l'émission (sur 133 autres coupures de M6
lues de même à l'œil, il vient à moins de 8 s de cette fin à 79, et plus de 30 s trop tard à 48 au
lieu de presque toutes).
Passé ses noirs, la coupure n'est sûre que si le logo dit où
l'émission reprend, et dans les cinq minutes ; sinon le saut fait sans le demander s'arrête à ses
noirs et le bouton reste jusqu'au retour du logo. Quand elle durerait ainsi plus de vingt minutes,
l'un et l'autre s'arrêtent à ses noirs. Rien n'en est sûr quand elle ne commence qu'après eux, un
logo étant resté tout du long, et le bouton ne vient qu'avec elle. Quand seul le logo de l'émission
ressort, il ne le dit que
s'il se voyait au moins les trois quarts des cinq minutes d'avant la coupure, et le saut s'arrête
alors 24 s avant son retour : autrement la météo d'avant le journal ou un générique passaient avec les
publicités (16 coupures de M6 sur 127 du 1er au 11 décembre 2026). Rien n'est passé sans le demander
non plus par-dessus ce que le logo d'une émission couvre plus de 32 s d'affilée, comme un court
programme entre deux publicités.
Toutes les vignettes sont alors lues, et les noirs aussi là où le logo disparaît, et une
coupure trouvée dans les noirs ne compte pas, même dans une coupure des vignettes ou des sous-titres,
quand les vignettes montrent l'émission revenue dès son début. Sur un **Chromecast**, c'est le
récepteur qui les cherche, de la même façon, mais il ne passe rien sans qu'on le demande : il affiche
**Passer la pub : OK** jusque là où l'émission reprend, ou jusqu'à la fin des noirs quand la coupure
durerait plus de vingt minutes.

### Fiches, séries et épisodes

- Cliquer sur un programme ouvre d'abord sa **fiche détaillée** (synopsis, casting, année,
  classification) plutôt que de le lire aussitôt. Elle regroupe ses autres diffusions disponibles,
  qui s'y ajoutent dès qu'elles arrivent, sans retarder la fiche ni la lecture.
- Comme dans l'application officielle, la fiche indique au-dessus du titre quand le programme a été
  **diffusé** (« Diffusé: 12 févr. ») ou jusqu'à quand il reste disponible (« Expire dans 6j »), et
  chaque épisode sa date de diffusion et sa durée (« 07 juin à 13h25 • 32m »). Sur le téléviseur, l'image du programme
  occupe le fond de la fiche. La fiche d'une série liste aussi, sous **À venir** dans le choix de la saison (ou seules, sous
  « Diffusions à venir », quand elle n'a aucun épisode en replay), ses prochaines
  diffusions (épisode, date et durée) : chacune ouvre sa propre fiche, où l'enregistrer d'avance, ce
  qu'un replay ne permet pas.
- Les vignettes portent l'épisode (« S16 E6 Agde »), la durée et l'année (« 52m • 2026 ») ou le nombre
  d'épisodes enregistrés, l'étiquette du programme (**REC** pour un enregistrement, l'heure de
  diffusion pour *Ce soir*) et le **logo de la chaîne** qui le propose. Elles gardent la forme de leur
  image : affiches en portrait, images en paysage, logos de chaînes sur un carré.
- Une série en rattrapage liste ses **épisodes disponibles**, avec un **sélecteur de saison** quand
  elle en compte plusieurs : elle s'ouvre, comme l'application officielle, sur la **saison la plus
  récente**. Vos épisodes **enregistrés** y figurent dans leur saison, à la place où le service les
  liste (à la fin de la saison sinon), marqués REC ; une saison dont il ne reste que des
  enregistrements figure aussi dans le choix.
  Le genre n'est écrit qu'une fois sous son titre (« Gastronomie • 5 saisons »).
- En tête de la fiche d'une série, le bouton de l'application officielle (« Reprendre S16 E46 »,
  « Commencez à regarder S16 E46 ») lit l'épisode du moment, repris là où il a été laissé, et suit ce
  qui a été regardé quand on revient sur la fiche ; sur le téléviseur, la fiche s'ouvre sur lui. Un
  épisode pas encore diffusé ouvre sa fiche, qui dit quand il passera.
- À la fin d'un épisode, l'**épisode suivant** s'annonce par un compte à rebours (« Commence dans
  9 s ») puis démarre tout seul, sur le téléphone comme sur le Chromecast, application en arrière-plan
  comprise. En pause, même déplacé aux dernières secondes, il attend que la lecture reprenne (tout au
  bout, la touche lecture du lecteur reprend l'épisode au début, sauf sur le Chromecast, qui s'arrête
  une seconde avant la fin et le termine). **À suivre** le lance aussitôt, **Regarder le générique**
  laisse l'épisode se terminer. Un épisode regardé jusqu'au générique reprend ensuite depuis le début.
- Un replay, un film ou un enregistrement reprend là où il a été laissé, sur cet appareil, un autre ou
  dans l'application officielle : etincelle part du plus avancé du point que Molotov garde pour le
  profil et de celui de l'appareil, que Molotov peut ignorer (la fin d'une diffusion sur Chromecast),
  et du début quand Molotov le dit terminé ou à moins de 15 s du générique, ou quand il a été vu
  jusqu'au bout sur cet appareil, quel que soit le point que Molotov garde, même un point plus récent
  venu d'un autre appareil.
- Un programme **pas encore diffusé** indique quand il passera (« Ce programme sera en direct dans
  4 jours. ») au lieu d'un « Regarder » qui échouerait. Sur le téléviseur, sa fiche s'ouvre sur
  son bouton d'enregistrement.

### Enregistrements

- Sur la fiche d'une chaîne en direct, le menu **Enregistrer** enregistre **l'épisode** en cours ou
  **la série** entière. La fiche d'une série offre **Enregistrer la série**, qui devient **Arrêter
  d'enregistrer la série** une fois l'enregistrement programmé.
- L'onglet **Enregistrements** (« Enregistrés » sur téléphone) les présente en grille, comme dans
  l'application officielle : une vignette par série indique son nombre d'épisodes et ouvre la liste des
  épisodes enregistrés, avec leur date. Une fine barre blanche au bas de l'image d'un épisode ou d'un
  programme commencé montre jusqu'où il a été regardé.
- Un enregistrement se lit depuis le DVR où qu'on l'ouvre : onglet, rangées *Vos enregistrements* de
  l'accueil, des films et des séries, fiche d'une série ou d'un épisode. Sur la fiche, chaque
  enregistrement montre son image, avec REC et ce qui en a été regardé, son épisode sur deux lignes et
  sa date ; le toucher (OK sur la TV) le lit.
- Les contenus à la demande (rattrapage, VOD, enregistrements) sont mis en **mémoire tampon** plus loin
  à l'avance, selon la mémoire de l'appareil, pour qu'une brève coupure réseau n'interrompe pas la
  lecture.

### Parcourir et chercher

- L'accueil réunit aussi les **applications des diffuseurs** (france.tv, MyTF1, M6+…) pour parcourir
  leur catalogue ; un abonnement peut être requis.
- L'en-tête d'une rangée (par ex. *En direct à la TV*) ouvre la **catégorie complète en grille**, avec
  le nom de la chaîne sous chaque programme et des **icônes de genre**. Quand cette grille est la page
  d'un onglet (*En direct à la TV* celle de **Direct**, *Chaînes en direct* celle de **Chaînes**, *Vos
  enregistrements* celle d'**Enregistrements**), la barre marque cet onglet, aussi sur les pages
  ouvertes depuis elle, sauf Chaînes sur téléphone, absent de sa barre ; Retour ramène à l'accueil.
- La grille de **toutes les chaînes** (TNT, chaînes thématiques Molotov…) s'ouvre avec **Tout voir**
  de la rangée *Chaînes en direct* de l'accueil, et sur la TV aussi avec l'onglet **Chaînes** (sur
  téléphone, sa place dans la barre du bas revient aux enregistrements). Ouvrir une chaîne propose son **direct**, ses **replays** et ses programmes **les plus
  vus**.
- Les **chaînes favorites** ouvrent cette grille, dans l'ordre que vous choisissez. Sur téléphone,
  l'**étoile** d'une chaîne l'ajoute ou la retire, et l'étoile de la barre du haut ouvre **Réorganiser
  les favoris** (▲ et ▼ déplacent une chaîne). Sur la TV, un **appui long sur OK** fait de même, et
  **Réorganiser les favoris** permet de saisir une chaîne avec OK puis de la déplacer avec Haut et Bas.
- Le **guide** couvre toutes les chaînes de l'offre sur 24 heures ; un épisode y porte le nom de sa
  série, son propre titre en dessous. Le programme en cours ouvre sa chaîne, pour le regarder en direct ;
  un autre ouvre sa propre page, pour voir ce que c'est ou l'enregistrer. Celle d'un programme pas encore
  commencé ne propose pas de le regarder et dit quand il commence, aussi sur les chaînes dont le guide
  n'a que des tranches de deux heures (FightBox, Trace…). Rouvert dans la demi-heure, il s'affiche
  aussitôt tel qu'il était et ne se recharge que s'il a plus de 5 minutes.
- Dans la **recherche**, **Tout voir** affiche une rangée de résultats en grille. Un programme proposé
  sur plusieurs chaînes n'apparaît qu'une fois, de préférence sur une chaîne de votre abonnement, et le
  nombre affiché en tête de rangée en tient compte ; deux séries du même titre sur deux chaînes sont
  en revanche deux séries, chacune avec ses épisodes et ses replays, et restent toutes deux, le logo de
  leur chaîne les distinguant. Une
  recherche vide l'indique par « Aucun résultat trouvé », et sur téléphone le clavier se ferme dès la
  recherche lancée.
- La recherche se **dicte** : sur téléphone, avec le micro du champ de recherche, présent si
  l'appareil a une reconnaissance vocale ; sur Google TV, avec la touche micro de la télécommande,
  clavier ouvert (fermé, elle lance une recherche Google TV hors de l'application), d'où le clavier
  qui s'ouvre de lui-même sur une recherche vide. L'application n'enregistre rien elle-même et ne
  demande pas l'accès au micro.
- Ce qui passe **en ce moment** reste à jour : le guide et les pages qui montrent des programmes en
  direct se rechargent d'eux-mêmes sans perdre la position dans la liste, toutes les 5 minutes tant
  qu'ils restent à l'écran, et au retour s'ils ont plus de 2 minutes (5 pour le guide). Les trois
  derniers onglets quittés (Accueil, Direct, Chaînes, Films ou Séries) s'affichent aussitôt s'ils sont
  rouverts dans la demi-heure, sauf si le système a manqué de mémoire. Sur téléphone, toute page se **rafraîchit** en tirant au-delà du haut ou
  du bas de la liste.
- Des **liens profonds** ouvrent une fiche depuis une application tierce (par ex.
  [multistream](https://github.com/renaudallard/multistream)) : `etincelle://series/{id}`,
  `etincelle://program/{id}` ou `etincelle://channel/{id}` (identifiants Fubo).

### Profils et compte

- Avec plusieurs profils, etincelle demande **Qui regarde ?** au démarrage, comme l'application
  officielle, quand le choix date de plus de deux jours ou que les profils ont changé.
- **Profils**, dans les paramètres, permet de changer de profil, d'en **ajouter** (jusqu'à la limite du
  compte), et avec **Modifier** de renommer un profil, de changer son avatar ou de le supprimer. Les
  chaînes favorites, l'accueil et les points de reprise suivent le profil choisi.
- Un compte protégé par la **validation en deux étapes** se connecte comme dans l'application
  officielle : après l'email et le mot de passe, etincelle demande le **code** envoyé par Molotov, avec
  **Renvoyer le code** s'il n'arrive pas.
- Sur Android TV, la connexion se fait par **code** plutôt qu'en tapant un mot de passe à la
  télécommande : le téléviseur affiche un **QR code** et un code à six chiffres, à saisir sur le
  téléphone dans **Paramètres > Connecter une TV** (ou sur molotov.tv/tv). La connexion par email reste
  disponible en secours.

### Paramètres

| Téléphone (engrenage de la barre du haut) | Android TV (onglet **Paramètres**) |
|---|---|
| Profils | Profils |
| Vignettes par ligne | Vignettes par ligne |
| Masquer les contenus verrouillés (non inclus dans l'abonnement) | |
| Passer les publicités automatiquement | Passer les publicités automatiquement |
| Icône monochrome (logo blanc) | |
| Récepteur Cast Fubo officiel (expérimental, redémarrage requis) | |
| Connecter une TV | Joignable à tout moment, dès le démarrage du téléviseur |
| Vérifier les mises à jour, Mises à jour automatiques | Mises à jour automatiques |
| Politique de confidentialité | Politique de confidentialité |
| Déconnexion (avec confirmation) | Déconnexion (avec confirmation) |

### Chromecast

- Sur téléphone, le flux en cours se **diffuse** vers un **Chromecast**, et la lecture passe d'un
  appareil à l'autre. Un direct **rembobiné** ou laissé **en pause** reprend au même endroit sur le
  Chromecast, y compris quand le flux doit être rechargé ou que l'on change de Chromecast, et garde sa
  place en revenant sur le téléphone (« Cet appareil ») ou en passant d'un téléviseur à un autre.
- Pendant la diffusion, l'application **reste sur la fiche du programme**. Une **barre persistante**
  en bas de l'écran affiche l'appareil, avec le logo Chromecast qui se remplit jusqu'à ce que la
  lecture démarre réellement. La toucher ouvre les **commandes de lecture** ; le retour arrière revient
  à la navigation sans interrompre la diffusion. Les **boutons de volume** du téléphone règlent le
  Chromecast, et le programme en cours est repéré sur la barre du téléviseur.
- **Se déconnecter (la lecture continue)**, sous « Cet appareil », libère le téléphone en laissant le
  programme se poursuivre sur l'application TV ou le Chromecast.
- Une **coupure Wi-Fi** passagère du téléphone n'arrête pas la diffusion : le téléphone reprend la
  main, et le Chromecast joue sans interruption. Quand etincelle rétablit la connexion sans les
  services Google, ce que l'on demande pendant ce temps est fait dès qu'elle revient : une pause, un
  autre programme choisi, ou l'arrêt du Chromecast par « Cet appareil » (dans les deux minutes
  environ). Avec le récepteur Fubo officiel (expérimental), « Cet appareil » peut alors laisser le
  Chromecast continuer. Si le programme choisi n'a pas pu l'atteindre, etincelle le dit. Quand le
  Chromecast répond mais ne le joue pas, etincelle revient à ce que ce téléphone y jouait encore, avec
  son épisode suivant et son point de reprise ; s'il n'y jouait rien, le lecteur se ferme. Par les services
  Google, un tel refus n'est pas signalé et, avec le récepteur Fubo officiel, l'épisode suivant peut alors partir
  avant la fin de ce qui joue. Un programme diffusé garde son **point de reprise** sur le
  téléphone, même arrêté depuis le téléviseur.
- D'un Chromecast vers l'application TV, ou vers un Chromecast joint directement, la lecture passe par
  le téléphone, qui en garde la place sans rien jouer.
- Certains téléphones cessent de trouver les Chromecast par les services Google, jusqu'à ce que l'on
  coupe puis rallume le Wi-Fi. etincelle les cherche donc aussi **par lui-même** sur le réseau Wi-Fi,
  et s'y connecte directement si les services Google n'y parviennent pas. Le Chromecast doit d'abord
  prouver qu'il est un appareil Cast authentique (certificat signé par Google, et non révoqué), puis
  tout fonctionne comme d'habitude, la notification de lecture comprise ; si la connexion est coupée,
  etincelle se reconnecte sans interrompre la lecture. Ce qu'il a trouvé ainsi quitte la liste dès que le téléphone quitte ce
  réseau Wi-Fi. Un Chromecast où le récepteur d'etincelle ne peut pas démarrer y figure aussi : le choisir affiche
  « Connexion au Chromecast impossible ».
- Si un **autre appareil** lance autre chose sur le Chromecast, etincelle n'y touche pas : il ne remet pas votre
  programme par-dessus, et « Cet appareil » reprend le vôtre sur le téléphone, là où il en était, sans arrêter le
  Chromecast. Avec le récepteur Fubo officiel (expérimental), il ne sait pas distinguer les deux. Une diffusion
  qui s'arrête avant que votre programme y soit envoyé ne coupe pas non plus ce qui y jouait, quel que soit le
  récepteur. Si vous vous êtes connecté sans avoir choisi de programme, ou si l'application a redémarré pendant la
  diffusion, « Cet appareil » arrête en revanche ce qui y joue ; choisir un autre appareil le laisse jouer. D'un
  Chromecast à un autre par les services Google, ce sont eux qui décident du sort du premier.
- Côté Chromecast aussi, les contenus à la demande sont mis en mémoire tampon plus loin à l'avance. La
  diffusion s'appuie sur un récepteur Cast Widevine personnalisé, hébergé séparément :
  [etincelle_receiver](https://github.com/renaudallard/etincelle_receiver).

### L'application TV pilotée depuis le téléphone

- L'application TV apparaît dans la liste **Lire sur** sous le nom du téléviseur suivi de « (appli
  TV) », les Chromecast y portant « (Chromecast) » puisqu'ils ont souvent le même nom. La liste est
  cherchée de nouveau tant qu'elle est ouverte, même pendant une diffusion.
- Le téléviseur lit ce que l'on choisit (direct, rattrapage, enregistrement) avec sa propre connexion,
  là où en était le téléphone, direct rembobiné compris, et enchaîne lui-même l'épisode suivant. S'il
  ne parvient pas à le lire, ou si la liaison se perd avant, la lecture revient sur le téléphone, là où
  elle en était. La barre de diffusion indique « Lecture sur » le téléviseur quand il lit, et
  « Connecté à » quand rien n'y passe.
- Toucher la barre ouvre une **télécommande** : ce qui passe, lecture/pause, recul de 10 s, avance de
  30 s, une **barre de lecture** à faire glisser ou à toucher pour aller n'importe où (tout un
  enregistrement ou un replay ; sur un direct, l'émission en cours, jusqu'où l'on peut rembobiner et
  jusqu'au direct, ou tout ce que la chaîne permet de rembobiner quand le téléphone ne sait pas ce qui
  passe, comme pour une chaîne lancée sur le téléviseur), avec l'heure ou la durée visée au-dessus, **Revenir au début** de l'émission en cours,
  **Revenir au direct** quand le téléviseur est en retard, **Passer la pub** quand il propose de passer
  une coupure, et les flèches, OK et Retour pour naviguer. Tant qu'on le pilote, le téléviseur ne lance
  pas son économiseur d'écran, et OK ou Retour répondent à sa proposition de mise à jour, jamais
  affichée par-dessus un programme.
- Seul un téléphone connecté au **même compte** Molotov peut piloter le téléviseur, et réciproquement :
  chacun le prouve à l'autre à partir du compte, sans envoyer le moindre identifiant sur le réseau
  local, et leurs échanges sont chiffrés. Mettez à jour les deux applications ensemble, qui doivent
  utiliser la même version du protocole. Se déconnecter du compte sur le téléviseur ferme la
  télécommande des téléphones de ce compte.
- Pour ménager la batterie, un téléphone dont on a quitté l'application ne reste relié que tant que le
  téléviseur lit ce qu'il a lancé, et pas au-delà de dix minutes de pause ou après la fin du programme ;
  il rétablit la liaison au retour dans l'application. Le téléviseur ne le tient au courant que lorsque
  quelque chose change, et toutes les dix secondes sinon. Un second téléphone du compte ne prend la
  main qu'en demandant quelque chose, pas en se reliant.
- L'application TV peut rester **joignable à tout moment**, comme un Chromecast : ouverte ou non,
  derrière l'économiseur d'écran ou une autre application, téléviseur en veille s'il garde sa connexion
  au réseau, et cela dès le démarrage du téléviseur. Une lecture lancée depuis le téléphone, ou une
  touche de sa télécommande, ouvre alors etincelle et réveille le téléviseur. Cela s'active et se
  désactive dans **Paramètres > Joignable à tout moment, dès le démarrage du téléviseur**, qui ouvre au
  besoin la page du système où autoriser l'application à se superposer aux autres. Sur « non », elle
  n'est joignable qu'à l'écran ou derrière l'économiseur d'écran ; sans cette autorisation, la lecture
  demandée pendant l'économiseur ne démarre que lorsque l'on réveille le téléviseur.

### Sur le téléphone

- La **lecture continue en arrière-plan** et écran verrouillé (le son seul, la vidéo reprenant au
  retour), avec une **notification de lecture** et des **commandes sur l'écran de verrouillage** :
  lecture/pause, recul de 10 s et avance de 30 s. Elles pilotent aussi le Chromecast pendant une
  diffusion, direct compris. Toucher la notification ramène dans l'application, et le point de reprise
  est enregistré dès que l'on quitte l'application.
- Sur un direct, leur titre est celui du **programme regardé** : il change à l'heure que donne le guide,
  parfois seulement prévue, et revient au précédent quand on rembobine jusque-là, sur le téléphone comme
  pendant une diffusion. Là où le guide ne sait plus ce qui passait, le dernier titre reste. Le guide est
  donc demandé aussi application quittée, tant que le direct joue : à chaque changement de programme, et
  au plus une fois par minute quand il n'a pas de réponse ou ne donne que l'heure prévue. Le Chromecast
  lui-même, les autres téléphones qui le pilotent et l'application relancée pendant une diffusion gardent
  le titre du lancement, comme le téléphone avec le récepteur Fubo officiel (expérimental).
- Relancée pendant une diffusion passant par les services Google, l'application la retrouve, et la
  notification en reprend aussitôt le titre.
- Un direct rembobiné retrouve sa place quand le flux doit être redemandé. Un lecteur que la reprise n'a
  pas pu relancer se ferme sur « Lecture impossible, réessayez ». L'écran ne reste allumé que pendant la
  lecture sur le téléphone, pas pendant une diffusion.

### Sur Android TV

- Une lecture qu'une erreur interrompt (adresse du flux périmée, coupure du réseau) reprend d'elle-même
  là où elle en était, direct rembobiné compris, de même qu'une chaîne choisie dans le guide du
  téléviseur. Après cinq échecs de suite, le lecteur se ferme et la page d'où il a été lancé affiche
  « Lecture impossible, réessayez ».
- En pause, l'écran n'est plus maintenu allumé : le téléviseur passe à son économiseur d'écran puis en
  veille comme d'habitude. Après cinq minutes d'économiseur d'écran, le programme cesse de se charger,
  et il est rechargé à sa place au retour. Quittée avec un programme en cours, l'application le met en
  pause et le reprend là où il en était, ou au direct si cela remonte plus loin que la fenêtre de
  rembobinage.
- L'application signale au système ce qu'elle lit (titre, celui du programme regardé sur un direct, et
  position) tant qu'elle est à l'écran : il peut la mettre en pause, la reprendre ou s'y déplacer, par
  exemple à la voix avec l'Assistant, mais ni y lancer autre chose, ni passer à un autre programme.
- etincelle publie une rangée **etincelle** de programmes recommandés sur l'écran d'accueil et place
  les programmes commencés dans **Continuer à regarder** (Watch Next), à partir des listes de Molotov.
  Elles se mettent à jour toutes les trois heures et chaque fois que l'on quitte l'application ; choisir
  un programme ouvre sa fiche. L'écran d'accueil Android TV classique les affiche ; le lanceur Google TV
  n'affiche pas les rangées des applications et, sur le Chromecast avec Google TV essayé, refuse les
  entrées de Watch Next.
- etincelle est aussi une **entrée TV** du système : ses chaînes, avec douze heures de programmes,
  rejoignent le **guide des chaînes** d'Android TV (l'onglet Direct de Google TV, là où il existe, ou
  l'application Chaînes en direct), et etincelle les lit elle-même. Le guide se met à jour au plus
  toutes les trois heures ; dans les paramètres du téléviseur, **Chaînes et entrées** ajoute les
  chaînes de l'entrée etincelle à la demande.

### Mises à jour

- etincelle **vérifie les mises à jour** sur GitHub à chaque démarrage (au plus une fois par heure),
  puis une fois par jour tant qu'elle reste ouverte, et propose d'installer la nouvelle version :
  l'APK téléphone sur le téléphone, l'APK TV sur la TV.
- **Installer** la télécharge, vérifie sa taille et son empreinte SHA-256 publiées par GitHub, puis la
  confie à l'installateur d'Android, qui demande confirmation. La première fois, etincelle ouvre la
  page où l'autoriser à installer des applications ; sur un téléviseur qui n'a pas cette page, elle
  indique le chemin : **Applications > Sécurité et restrictions > Sources inconnues**, puis etincelle.
  Sur le téléviseur, Android ferme etincelle une fois la mise à jour installée : rouvrez-la depuis
  l'écran d'accueil.
- Avec **Mises à jour automatiques** (désactivé par défaut, à partir d'Android 12), etincelle ne
  demande plus rien : elle télécharge la nouvelle version en silence et l'installe quand on quitte
  l'application alors que rien n'est lu, diffusé ou en cours de chargement, ni aucune connexion au
  compte en attente de son code. Une version déjà téléchargée ne l'est pas de nouveau. Sur le téléviseur,
  l'économiseur d'écran ne compte pas comme quitter l'application, et la mise à jour s'installe aussi
  une heure après l'avoir quittée sur un programme, dont la place est déjà enregistrée. etincelle doit
  déjà être autorisée à installer des applications, ce dont une première mise à jour à la main se
  charge. Google Play Protect peut encore afficher sa propre demande ; si Android réclame une
  confirmation ou si l'installation échoue, la version est proposée à l'ouverture suivante. **Vérifier
  les mises à jour** propose toujours l'installation immédiate.

La [politique de confidentialité](PRIVACY.md) dit ce que les applications envoient, et à qui ; elle
s'ouvre aussi depuis **Paramètres**.

## Captures d'écran

Téléphone (Jetpack Compose, Material 3) :

<p align="center">
  <img src="docs/screenshots/phone-home.png" width="240" alt="Téléphone, accueil avec chaînes en direct et carrousels">
  <img src="docs/screenshots/phone-guide.png" width="240" alt="Téléphone, guide des programmes (EPG)">
  <img src="docs/screenshots/phone-search.png" width="240" alt="Téléphone, résultats de recherche">
</p>

Android TV (Compose for TV, navigation D-pad) :

<p align="center">
  <img src="docs/screenshots/tv-browse.png" width="640" alt="Android TV, navigation avec onglets en haut et carrousels de chaînes">
</p>

## Installation

Téléchargez l'APK signé pour votre appareil depuis la
[dernière version](https://github.com/renaudallard/etincelle/releases/latest) :

| Appareil | Fichier |
|---|---|
| Téléphone / tablette | `etincelle-<version>-mobile.apk` |
| Android TV | `etincelle-<version>-tv.apk` |

Les deux fonctionnent sur Android 7.0+ (`minSdk 24`) et sont auto-signés, donc Android vous demande
d'autoriser l'installation depuis une source inconnue. La connexion nécessite un compte payant
**Molotov Extra** sur Fubo et une connexion depuis l'UE.

**Téléphone / tablette**

1. Téléchargez `etincelle-<version>-mobile.apk` sur l'appareil, ou installez-le par USB avec
   `adb install etincelle-<version>-mobile.apk`.
2. Autorisez « Installer des applications inconnues » pour votre navigateur ou gestionnaire de
   fichiers si demandé.
3. Ouvrez **etincelle** et connectez-vous.

**Android TV** (pas de navigateur, à charger en sideload)

- Par adb : `adb connect <ip-tv>` puis `adb install etincelle-<version>-tv.apk`, ou
- copiez l'APK sur une clé USB, ou poussez-le avec un utilitaire de sideload (par ex. *Send files to
  TV*, *Downloader*), puis ouvrez-le.

Les builds téléphone et TV sont des paquets distincts (`it.allard.etincelle` et
`it.allard.etincelle.tv`), que l'on peut installer côte à côte. Pour construire les APK vous-même,
voir [Construction](#construction).

## Architecture du projet

```
etincelle/
├── app-mobile/             application téléphone/tablette (Compose, Material3, Media3)
├── app-tv/                 application Android TV (Compose for TV, navigation + lecture au D-pad)
├── core/
│   ├── designsystem/       jetons du thème sombre Molotov-4.27 + composants + icônes de genre
│   ├── model/              types métier en Kotlin pur (PlaybackSource, DrmSpec, UserSession)
│   ├── domain/             l'interface MolotovRepository (abstraction du backend)
│   ├── network/            OkHttp/Retrofit/Moshi + intercepteurs Fubo + session + TokenStore
│   ├── player/             lecture Media3 : MediaItem Widevine, direct (barre de programme, retour au
│   │                       début), reprise après une erreur, mémoire tampon, points de reprise
│   ├── cast/               diffusion Chromecast Widevine, par Play Services ou en direct (téléphone)
│   ├── remote/             télécommande de l'application TV : découverte, poignée de main, messages
│   └── ui/                 MainViewModel/UiState partagés + vérif. de mise à jour GitHub
├── data/
│   └── fubo/               FuboRepository (implémente MolotovRepository) + DTO/mappers + DI
└── gradle/libs.versions.toml   catalogue de versions
```

Les deux applications affichent le même catalogue `papi` et lisent les mêmes flux ; seule la couche UI
Compose diffère (Material3 + barre inférieure sur téléphone, lignes Compose-for-TV + focus D-pad sur
TV). La couche de présentation (`core:ui`) ne dépend que de l'interface `MolotovRepository` de
`core:domain`, le backend reste donc interchangeable. Les tests unitaires couvrent les intercepteurs,
les mappers DTO vers métier/DRM, le rafraîchissement des jetons, la logique de lecture (points de
reprise, direct, mémoire tampon, épisode suivant), la recherche et l'authentification des Chromecast,
le protocole de la télécommande TV, la vérification des mises à jour et le `MainViewModel`.
L'injection de dépendances est un petit `AppContainer` manuel (Hilt serait surdimensionné pour une
application à un seul ViewModel et un seul backend ; il pourra être ajouté si le graphe grandit).

## Construction

Prérequis sur la machine de build :

- Android SDK avec `platforms;android-36` et `build-tools;35.0.0`, la version qu'AGP 8.12 utilise
  (`sdkmanager "platforms;android-36" "build-tools;35.0.0"`).
- **JDK 21** pour Gradle (Gradle 8.14 ne fonctionne pas sous le JDK 25). Le JDK du daemon Gradle est
  fixé dans `gradle.properties` via `org.gradle.java.home` ; adaptez le chemin à votre machine.
- Le wrapper Gradle (Gradle 8.14) est versionné ; utilisez `./gradlew`, pas un Gradle système.
- L'emplacement du SDK va dans `local.properties` (`sdk.dir=/chemin/vers/Android/Sdk`).

```bash
./gradlew :app-mobile:assembleGithubDebug      # APK debug téléphone/tablette
./gradlew :app-tv:assembleGithubDebug          # APK debug Android TV
```

Chaque application existe en deux variantes, qui portent le même identifiant et la même signature :

- **github**, celle des versions publiées sur GitHub, vérifie et installe elle-même ses mises à jour.
- **play** est destinée à Google Play, qui met lui-même ses applications à jour et interdit qu'elles le
  fassent autrement : elle n'a ni la vérification des mises à jour, ni le réglage **Mises à jour
  automatiques**, ni les permissions d'installation (`:app-mobile:bundlePlayRelease`,
  `:app-tv:bundlePlayRelease`).

## Chaîne d'outils

Kotlin 2.4, AGP 8.12, Gradle 8.14, Jetpack Compose (BOM 2025.06), Compose for TV (`androidx.tv`),
AndroidX Media3 1.7. `compileSdk`/`targetSdk` = 36, `minSdk` = 24.

## Remerciements

Merci à [@edouardallard](https://github.com/edouardallard) pour le logo.

## Licence

BSD 2-Clause. Voir [LICENSE](LICENSE).
