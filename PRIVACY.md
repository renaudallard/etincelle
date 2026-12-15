# Privacy policy

*Version française plus bas.*

etincelle is an unofficial client for the Molotov TV service, for Android
phones and tablets and for Android TV. It is not affiliated with Molotov or
Fubo. This policy covers both apps, whether installed from Google Play or
from GitHub.

etincelle sends nothing to its developer. It has no advertising, no
analytics and no crash reporting of its own, and its developer runs no
service that receives your account, what you watch or anything about you.

## What the apps send, and to whom

**The Molotov service.** etincelle is a player for your Molotov account, so
it sends the service, run by Molotov and Fubo, what any Molotov app sends:
your email address and password when you sign in (or the code shown by a
TV), then the session tokens the service returned; the profile you chose;
the pages, programmes and streams you ask for; where you stopped in a
programme, so that it can be resumed; the recordings and favourites you
set; and an identifier of the installation, a random number etincelle
generates on first start, which is not derived from your device. Videos,
images and playback licences come from the service's delivery networks,
which see your IP address like any server. Their use of this data is
governed by Molotov's own privacy policy.

**Google Cast, on the phone.** Looking for Chromecasts and casting to them
goes through Google's Cast library in Google Play services, which reports
to Google how casting is used: discovery and session events and
information about the device and the app, not what you watch. When you
cast, the phone gives the Chromecast the address of the stream and the
session tokens needed to play it and to save where you stopped.

**The cast receiver page.** The Chromecast loads the page that plays the
stream from arnor.org, a web server run by the developer of etincelle. It
is a static page: like any web server, arnor.org sees the IP address of
the Chromecast that asks for it, and receives nothing about you. Your
account and what you watch go from the phone to the Chromecast and from
the Chromecast to the Molotov service, never to arnor.org.

**Your own network.** The phone looks for Chromecasts and for etincelle TV
apps on the Wi-Fi network it is on. A phone and a TV app prove to each
other that they are signed in to the same account without sending any
identifier of it, and what they then exchange is encrypted.

**GitHub, in builds installed from GitHub only.** These builds ask GitHub
whether a newer release exists, at start and once a day, and download it
from GitHub when you accept or when automatic updates are on. GitHub sees
your IP address. Builds from Google Play do not do this.

**The TV's home screen and channel guide, on Android TV.** The TV app
gives the system the programmes it suggests, the ones you started and its
channel list, so that the TV's launcher and channel guide can show them.
This stays on the TV.

**The speech recogniser of your device, when you dictate a search.** On the
phone, the microphone button of the search opens the speech recognition
your device already has (Google's, on most phones), which listens and
hands etincelle the words it understood. On a TV, the remote's own
microphone button does the same without etincelle asking for it. What you say goes to that
recogniser, under its own privacy policy, and nowhere else; etincelle does
not record sound and does not ask for the microphone. The words are then
sent to the Molotov service as a search, like a search you type.

## What is kept on your device

Your session tokens, the installation identifier, where you stopped in
each programme and your settings are kept in the app's private storage.
They are excluded from Android backups and device transfers. Signing out
erases the session and the resume points; uninstalling the app erases
everything. Your password is not kept.

For the live channels whose advert breaks the app finds by itself, it
also keeps, per channel, the sizes of the video frames of the breaks
around what you watch and when they aired, to recognise an advert or a
trailer that airs again, on that channel or another of them. This holds
no picture and no sound and never
leaves the device. It is not erased by signing out. What is older than
three days is no longer used, and a channel's file is deleted once it
has learnt nothing for three days, the next time one of these channels
is watched behind the live point.

For the live channels whose pictures it reads for advert breaks, it also
keeps the logos it learnt from those pictures, at most sixteen per
channel: where each logo's edges are and how strong they are, no picture.
This never leaves the device and is not erased by signing out; a logo not
learnt again for a month is given up the next time another is learnt, and
a channel's file is deleted once nothing was learnt on it for a month.

On those channels, for each of the last hundred advert breaks it placed,
it also keeps a grey mosaic of 30 by 15 blocks of the pictures without
the channel's logo just before and after the adverts (450 bytes each, too
coarse to show any detail), to recognise the channel's advert cards,
jingles and trailers at the next breaks. This never leaves the device and
is not erased by signing out; a break's are given up after a month, and a
channel's file is deleted once nothing was learnt on it for a month.

## Your account

etincelle creates no account: you sign in to an account you opened with
Molotov. To see, change or delete that account and its data, use Molotov's
own site and apps.

## Children

etincelle is not directed at children.

## Contact

Questions and requests: https://github.com/renaudallard/etincelle/issues

## Changes

Changes to this policy are published in this file, whose history is
public.

---

# Politique de confidentialité

etincelle est un client non officiel du service de télévision Molotov,
pour téléphones et tablettes Android et pour Android TV. Il n'a aucun lien
avec Molotov ni Fubo. Cette politique vaut pour les deux applications,
installées depuis Google Play ou depuis GitHub.

etincelle n'envoie rien à son développeur. Il n'a ni publicité, ni mesure
d'audience, ni rapport de plantage de son fait, et son développeur
n'exploite aucun service qui reçoive votre compte, ce que vous regardez ou
quoi que ce soit vous concernant.

## Ce que les applications envoient, et à qui

**Le service Molotov.** etincelle est un lecteur pour votre compte
Molotov : il envoie donc au service, exploité par Molotov et Fubo, ce
qu'envoie toute application Molotov : votre adresse e-mail et votre mot de
passe à la connexion (ou le code affiché par un téléviseur), puis les
jetons de session rendus par le service ; le profil choisi ; les pages,
programmes et flux que vous demandez ; l'endroit où vous vous êtes arrêté
dans un programme, pour pouvoir le reprendre ; les enregistrements et
favoris que vous réglez ; et un identifiant de l'installation, un nombre
aléatoire qu'etincelle génère au premier démarrage, sans rapport avec
votre appareil. Les vidéos, les images et les licences de lecture viennent
des réseaux de diffusion du service, qui voient votre adresse IP comme
tout serveur. L'usage de ces données relève de la politique de
confidentialité de Molotov.

**Google Cast, sur le téléphone.** La recherche des Chromecast et la
diffusion passent par la bibliothèque Cast de Google, dans les services
Google Play, qui rapporte à Google l'usage de la diffusion : événements de
découverte et de session et informations sur l'appareil et l'application,
pas ce que vous regardez. Quand vous diffusez, le téléphone donne au
Chromecast l'adresse du flux et les jetons de session nécessaires pour le
lire et pour enregistrer où vous vous êtes arrêté.

**La page du récepteur Cast.** Le Chromecast charge la page qui lit le
flux depuis arnor.org, un serveur web tenu par le développeur
d'etincelle. C'est une page statique : comme tout serveur web, arnor.org
voit l'adresse IP du Chromecast qui la demande, et ne reçoit rien à votre
sujet. Votre compte et ce que vous regardez vont du téléphone au
Chromecast et du Chromecast au service Molotov, jamais à arnor.org.

**Votre propre réseau.** Le téléphone cherche les Chromecast et les
applications TV d'etincelle sur le réseau Wi-Fi où il se trouve. Un
téléphone et une application TV se prouvent l'un à l'autre qu'ils sont
connectés au même compte sans en envoyer le moindre identifiant, et ce
qu'ils échangent ensuite est chiffré.

**GitHub, dans les versions installées depuis GitHub uniquement.** Ces
versions demandent à GitHub s'il existe une version plus récente, au
démarrage et une fois par jour, et la téléchargent depuis GitHub quand
vous l'acceptez ou que les mises à jour automatiques sont activées.
GitHub voit votre adresse IP. Les versions de Google Play ne le font pas.

**L'écran d'accueil et le guide des chaînes du téléviseur, sur Android
TV.** L'application TV remet au système les programmes qu'elle suggère,
ceux que vous avez commencés et sa liste de chaînes, pour que l'écran
d'accueil et le guide des chaînes du téléviseur puissent les afficher.
Cela reste sur le téléviseur.

**La reconnaissance vocale de votre appareil, quand vous dictez une
recherche.** Sur téléphone, le bouton au micro de la recherche ouvre la
reconnaissance vocale dont votre appareil dispose déjà (celle de Google,
sur la plupart des téléphones), qui écoute et rend à etincelle les mots
qu'elle a compris. Sur un téléviseur, la touche micro de la télécommande
fait de même sans qu'etincelle le demande. Ce que vous dites va à cette reconnaissance vocale, selon
sa propre politique de confidentialité, et nulle part ailleurs ; etincelle
n'enregistre aucun son et ne demande pas l'accès au micro. Les mots sont
ensuite envoyés au service Molotov comme une recherche, de même qu'une
recherche tapée.

## Ce qui est conservé sur votre appareil

Vos jetons de session, l'identifiant de l'installation, l'endroit où vous
vous êtes arrêté dans chaque programme et vos réglages sont conservés
dans le stockage privé de l'application. Ils sont exclus des sauvegardes
Android et des transferts entre appareils. La déconnexion efface la
session et les points de reprise ; la désinstallation efface tout. Votre
mot de passe n'est pas conservé.

Pour les chaînes en direct dont l'application trouve elle-même les
coupures publicitaires, elle retient aussi, par chaîne, la taille des
images des coupures autour de ce que vous regardez et l'heure de leur
diffusion, afin de reconnaître une publicité ou une bande-annonce
rediffusée, sur cette chaîne ou une autre d'entre elles. Cela ne contient
ni image ni son et ne quitte jamais
l'appareil. La déconnexion ne l'efface pas. Ce qui a plus de trois jours
ne sert plus, et le fichier d'une chaîne est supprimé quand elle n'a
rien appris depuis trois jours, à la prochaine lecture d'une de ces
chaînes en différé.

Pour les chaînes en direct dont elle lit les vignettes pour les coupures,
elle garde aussi les logos appris sur ces vignettes, seize au plus par
chaîne : l'endroit des contours de chaque logo et leur force, aucune
image. Cela ne quitte jamais l'appareil et la déconnexion ne l'efface pas ;
un logo qui n'a pas été réappris depuis un mois est abandonné la prochaine
fois qu'un autre est appris, et le fichier d'une chaîne est supprimé
quand rien n'y a été appris depuis un mois.

Sur ces chaînes, pour chacune des cent dernières coupures publicitaires
qu'elle a placées, elle garde aussi une mosaïque grise de 30 sur 15 des
vignettes sans le logo de la chaîne juste avant et juste après les
publicités (450 octets chacune, trop grossière pour montrer un détail),
pour reconnaître les cartons, jingles et bandes-annonces de la chaîne aux
coupures suivantes. Cela ne quitte jamais l'appareil et la déconnexion ne
l'efface pas ; celles d'une coupure sont abandonnées au bout d'un mois, et
le fichier d'une chaîne est supprimé quand rien n'y a été appris depuis un
mois.

## Votre compte

etincelle ne crée aucun compte : vous vous connectez à un compte ouvert
auprès de Molotov. Pour consulter, modifier ou supprimer ce compte et ses
données, utilisez le site et les applications de Molotov.

## Enfants

etincelle ne s'adresse pas aux enfants.

## Contact

Questions et demandes : https://github.com/renaudallard/etincelle/issues

## Modifications

Les modifications de cette politique sont publiées dans ce fichier, dont
l'historique est public.
