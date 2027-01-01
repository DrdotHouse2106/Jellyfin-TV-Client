# Quallenkino – für Jellyfin (Jellyfin-TV-Client)

[![Spendier mir einen Kaffee](https://img.shields.io/badge/☕_Spendier_mir_einen_Kaffee-PayPal-0070ba?style=for-the-badge&logo=paypal&logoColor=white)](https://paypal.me/DrdotHouse)

> [!TIP]
> **Tester gesucht!** Du möchtest meine Apps vor allen anderen ausprobieren – auf iPhone, Android, Fire TV, Android TV oder LG webOS? Schreib eine kurze E-Mail an **tester.entwickler@zockerdb.de** mit deinem Namen, deinen Geräten und der E-Mail-Adresse deiner Apple-ID bzw. deines Google-Kontos. Ich trage dich ein, und du bekommst Bescheid, sobald es eine neue App oder Version zum Testen gibt. Deine Angaben bleiben privat und werden nur dafür verwendet.

Angepasste Version der offiziellen **Jellyfin-App für Android TV und Fire TV** ([jellyfin/jellyfin-androidtv](https://github.com/jellyfin/jellyfin-androidtv)) mit einer Startseite im Kino-Stil und persönlichen Empfehlungen vom Plugin [Local Recommendations](https://github.com/DrdotHouse2106/Quallenkino-Empfehlungen).

**Plugins auf dem Jellyfin-Server** – keines ist Pflicht, die App läuft auch ohne, nur ohne die jeweiligen Zusatzfunktionen:

| Plugin | Wofür | Ohne Plugin |
|---|---|---|
| [Local Recommendations](https://github.com/DrdotHouse2106/Quallenkino-Empfehlungen) **ab 12.9.0** (empfohlen) | Empfehlungen „für dich“ mit Begründung, Banner-Vorschläge, Top 10 über alle Benutzer, Daumen hoch/runter, „Heute im TV für dich“, Live-TV-Besetzung (mit XMLTV) | keine Empfehlungs-Zeilen, Top 10 nur aus Sicht der App, Banner zeigt die neuesten Titel |
| [Jellyfin Enhanced](https://github.com/n00bcodr/Jellyfin-Enhanced) mit eingerichtetem Jellyseerr | Anfragen („+“ in der Navigation), Personenseiten, „Für dich“-Vorschläge zum Anfragen | kein „+“ (außer mit eigener Jellyseerr-Adresse und API-Schlüssel) |
| [Intro Skipper](https://github.com/intro-skipper/intro-skipper) (oder andere Mediensegmente) | Knopf „Überspringen“ für Intro und Abspann | kein Überspringen |

## Funktionen

**Startseite**
- Navigation am linken Rand, großer Infobereich mit Logo, Eckdaten und Beschreibung
- Banner mit wechselnden Vorschlägen und den Knöpfen Abspielen / Mehr Infos / Trailer; nach dem Anmelden ist „Abspielen“ ausgewählt. Mit „Links“ und „Rechts“ am Rand der Knöpfe wechselt man zum vorherigen bzw. nächsten Vorschlag
- **Trailer-Vorschau im Banner:** nach drei Sekunden läuft oben der Trailer vom Server (mit Ton bei 75 %, abschaltbar); das Banner wechselt erst nach dem Trailer weiter. Ab 1.39.0 läuft die Vorschau auch, wenn die Auswahl auf einem Film oder einer Serie in einer Reihe stehen bleibt (abschaltbar: „Trailer-Vorschau in Reihen“)
- „Trailer“ öffnet den Trailer im Vollbild in der App (vom Server, sonst YouTube); „Zurück“ schließt ihn. Deutsche Untertitel nur bei fremdsprachigen Trailern
- Zeilen **Empfohlene Filme / Serien für dich** und **Heute im TV für dich** * – langer OK-Druck auf eine Sendung: „Seltener vorschlagen“, „Weniger <Genre>“, „Nie mehr vorschlagen“ (mit „Rückgängig“, ab Plugin 12.58; auch als Knopf auf der Sendungsseite)
- **Warum empfohlen?** Kurze Begründung im Infobereich und auf der Detailseite, z. B. „Weil du „…“ geschaut hast“ oder „Nächster Teil nach „…““ (Plugin ab 12.9.0) *
- **Filmreihen für dich:** Karten wie im Web mit Bild und Name der Reihe, Fortschrittsbalken und „1 von 3 gesehen · Weiter mit Teil 2“; ein Klick öffnet die Reihen-Seite mit allen Teilen (gesehene mit Haken) und dem Knopf „Weiter mit Teil n“; auf der Detailseite eines Films „Weitere Teile der Reihe“ in Erscheinungsreihenfolge * (ab Plugin 12.45)
- **Momente:** zeitabhängige Zeilen vom Server, z. B. „Läuft heute im TV – hier ohne Werbung“ (Sendungen, die es auch als Datei auf dem Server gibt), „Neu diese Woche“, „Vor dem Kinostart: Hol die Reihe nach“, „Heute vor X Jahren“ – Auswahl und Reihenfolge bestimmt der Server, Begründung im Infobereich * (ab Plugin 12.46)
- **Kommende Folgen auf der Serienseite:** grüner Hinweis „Neu: S02E05“ für heute erschienene Folgen (auf der Karte mit „NEU“ markiert) und blauer Hinweis auf die nächste Folge mit Termin, Sender und Folgentitel – wie im Web * (ab Plugin 12.52, mit Sonarr)
- **Demnächst:** neue Folgen (Sonarr) und Filme (Radarr), die bald kommen, mit Termin als Untertitel; ein Klick auf eine Folge zeigt Staffel/Folge, Tag, Uhrzeit, Sender, Beschreibung und „Zur Serie“ (ab Plugin 12.49), Filme zeigen Titel, Jahr, Termin und Beschreibung * (ab Plugin 12.48)
- **Saison-Zeile:** zur passenden Zeit z. B. „Weihnachtsfilme“, „Halloween“ oder „Ostern“, direkt nach „Als Nächstes“ * (ab Plugin 12.45)
- **Top 10 bei euch:** die meistgesehenen Filme und Serien aller Benutzer der letzten 60 Tage, mit großen Zahlen *
- **Welten:** große Kacheln mit Logo für Marvel, Disney, Pixar, Minions & Co., DreamWorks, DC, Star Wars, Wizarding World, Mittelerde, James Bond, Jurassic Park und Studio Ghibli (Logos und Liste vom Plugin Local Recommendations); jede Welt hat eine eigene Seite mit Filmreihen (z. B. Avengers, Iron Man), Filmen, Serien und Neuem. Zusammengestellt über Studios und Sammlungen, nur Welten mit mindestens 5 Titeln
- Genre-Zeilen mit zufälligen Titeln, feste Reihenfolge mit Ein/Aus-Schaltern
- 24-Stunden-Uhr

**Detailseite**
- **Hintergrund-Trailer:** auf der Detailseite startet der Trailer automatisch im Hintergrund – vom Server groß mit Verlauf, sonst YouTube im Fenster. Deutsche Trailer zuerst, sonst mit Kennzeichnung (z. B. EN, OmU)
- Knopfleiste seitlich scrollbar, damit alle Knöpfe Platz haben

**Bewerten und Anfragen**
- **Daumen hoch / runter** („Gefällt mir“ / „Nichts für mich“) auf der Detailseite, im Player (Knopf „Bewerten“) und auf dem Bildschirm „Nächste Folge“. Folgen bewerten ihre Serie. „Gefällt mir“ zählt für die Empfehlungen wie ein Favorit, „Nichts für mich“ wird nie empfohlen und macht ähnliche Titel seltener *
- **Anfragen über Jellyseerr:** Ist auf dem Server das Plugin „Jellyfin Enhanced“ mit Jellyseerr eingerichtet, erscheint links ein „+“ zum Suchen; jeder Treffer hat eine Detailseite (Inhalt, Besetzung, Staffeln, Trailer, „Das könnte dir auch gefallen“) mit „Anfragen“ bzw. „Staffeln wählen“; OK auf einen Schauspieler öffnet seine Personenseite mit Filmen und Serien. Ohne Suchbegriff zeigt die Seite „Für dich“: passende Titel, die es noch nicht auf dem Server gibt, neuere zuerst – ohne Schlüssel am Fernseher, unter dem eigenen Benutzer. Ohne das Plugin erscheint nichts (optional: eigene Jellyseerr-Adresse und API-Schlüssel)

**Player**
- **Intro und Abspann überspringen:** der Knopf „Überspringen“ füllt sich in 5 Sekunden, dann wird übersprungen; „Zurück“ bricht ab
- **Intelligente Untertitel:** bei Ton in der eigenen Sprache keine Untertitel (außer erzwungene); die Wahl gilt für die nächsten Folgen der Serie
- **Ton & Untertitel in einem Fenster** (zwei Spalten)
- schnellere Suche mit Ergebnissen schon beim Tippen; „Runter“ führt aus dem Suchfeld direkt zu den Ergebnissen

**Live-TV**
- **Besetzung und Regie** auf der Detailseite einer Sendung (Reihe „Besetzung“) und im Programmführer – aus dem EPG über das Plugin „Local Recommendations“ (ab **12.7.1**, mit eingerichtetem XMLTV). OK auf einen Darsteller öffnet seine Personenseite (über Jellyseerr)

**Sonstiges**
- Profilauswahl „Wer schaut gerade?“ mit farbigen Kacheln und „Profile verwalten“ – erscheint bei jedem Start und nach mehr als 10 Minuten im Hintergrund (nicht während einer Wiedergabe). Es wird nie automatisch das letzte Profil angemeldet; die Anmeldung jedes Profils bleibt gespeichert, ein Klick aufs Profilbild genügt (keine PIN). So schaut niemand aus Versehen im Konto eines anderen und die Empfehlungen bleiben persönlich
- Empfehlungen nach Tageszeit und aus Suchen und angesehenen Titeln (Plugin Local Recommendations ab 12.36) – abschaltbar und löschbar unter Einstellungen → „Suchen und angesehene Titel für Empfehlungen nutzen“
- Heimnetz: Mit eingetragener lokaler Server-Adresse (Einstellungen → Heimnetz) spricht die App zu Hause direkt mit dem Server. Die Adresse gilt nur in dem Netz, in dem sie gespeichert wurde – in fremden Netzen bleibt es bei der normalen Adresse
- Profilbild selbst wählen: Figur und Hintergrundfarbe (Katalog und Bild vom Plugin Local Recommendations ab 12.22) – über „Profile verwalten“ oder Einstellungen → Konto
- **Anime-Untertitel (ASS/SSA) mit allen Effekten** (libass: Schriften aus der Datei, Schilder, Karaoke) – ohne Umwandeln auf dem Server; abschaltbar unter „Untertitel-Effekte“
- **Bildschirmschoner** mit persönlichen Empfehlungen statt Zufall (nur Ungesehenes, nichts Angefangenes – wie im Web), auf Wunsch mit **Trailern** vom Server (nur echte Trailer, keine anderen Extras); er startet nie, solange ein Video oder Trailer läuft
- **Autostart** beim Einschalten des Geräts (bis Android 9, z. B. Fire TV Stick mit Fire OS 7; standardmäßig aus)
- Steuerung komplett per Handy, z. B. mit [Jellyfin Remote](https://github.com/DrdotHouse2106/Quallenkino-Fernbedienung)
- **Einschlaf-Timer** (ab 1.47.9): 15/30/45/60/90 Min. oder „Bis zum Ende der Folge“, im Player und in den Schnelleinstellungen; eine Minute vorher fragt die App nach. Dazu **„Schaust du noch?“** nach mehreren Folgen am Stück (Vorgabe 3, einstellbar bzw. abschaltbar).
- **Auf anderem Fernseher mitgucken** (ab 1.51.0): Im Player ein zweites Gerät mit offenem Quallenkino und demselben Profil wählen – dort startet der Titel an derselben Stelle und gleicht sich laufend an. Pause, Spulen und die nächste Folge gelten auf beiden. Hakt der zweite Fernseher, läuft der erste weiter. Auch bei Live-TV: Beide zeigen denselben Sender gleichzeitig, wer voraus ist, wartet kurz; Umschalten gilt auf beiden. Das genaue Angleichen klappt nur, wenn der Sender unverändert (TS) ankommt, nicht bei umgewandeltem Live-TV.
- **Immer zusammen** (ab 1.51.0): Zwei Fernseher fest koppeln – was auf einem startet, läuft auch auf dem anderen, sobald dort Quallenkino offen ist. „Zurück“ beendet beide; geht ein Gerät aus, läuft das andere weiter. Aufheben im Player oder in den Schnelleinstellungen
- **Gerätename** (ab 1.51.0): beim Anmelden und unter Schnelleinstellungen festlegen, wie das Gerät für andere Fernseher, die Handy-Fernbedienung und den Server heißt
- **„Dein Kinojahr“** (ab 1.47.9, Plugin ab 12.66)*: Jahresrückblick des Profils – Stunden, Filme, Folgen, Top-Titel, Genres, Besetzung. Im Dezember und Januar als Hinweis auf der Startseite, ganzjährig in den Schnelleinstellungen.
- **Gedächtnis für Wiedergabe-Probleme** (ab 1.47.9): Hängt der Bild-Decoder bei einer Kombination aus Codec, Auflösung und HDR, merkt sich das Gerät das und lässt solche Titel gleich vom Server umwandeln. In den Schnelleinstellungen sichtbar und löschbar; nach einem App- oder System-Update wird neu probiert.

\* benötigt das Server-Plugin „Local Recommendations“ (Top 10 über alle Benutzer und Daumen ab **12.6.0**, Live-TV-Besetzung ab **12.7.1**, Begründungen ab **12.9.0**). Ohne Plugin funktioniert die App normal, nur ohne diese Zeilen.

Alles andere ist wie in der offiziellen App: Player, Live-TV, Intro Skipper, Bedienung mit der Fernbedienung.

> English version: [README.en.md](README.en.md) · Original-README: [README.upstream.md](README.upstream.md)

> [!NOTE]
> Basis ist die offizielle App **v0.20.3** (GPL v2). Alle Rechte an der eigentlichen App liegen beim Jellyfin-Team. Die eigenen Änderungen sind mit Kommentaren „Jellyfin-TV-Client“ markiert, neue Dateien liegen in `tvclient/`. Alle Änderungen: [CHANGELOG-TV.md](CHANGELOG-TV.md).

## Download

Immer die neueste Version:

- **Fire TV / Android TV:** https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/latest/download/quallenkino.apk
- **Amazon Appstore:** Für den Store gibt es ab 1.36.1 eine eigene Fassung `quallenkino-vX-amazon.apk` (im jeweiligen Release) – ohne Selbst-Update und ohne die Berechtigung „Apps installieren“; sie bekommt Updates nur über den Store.

## Voraussetzungen

- Jellyfin-Server 12. Empfohlen: Plugin **Local Recommendations ab 12.9.0** (Empfehlungen mit Begründung, Filmreihen, Top 10, Daumen, Live-TV-Besetzung; ältere Versionen ab 12.6.0 gehen ohne Besetzung und Begründungen). Optional: **Jellyfin Enhanced** mit Jellyseerr (Anfragen). Die früheren Abschnitte aus „Home Screen Sections“ bringt Local Recommendations ab 12.48 selbst mit (Demnächst, Momente …).
- Android TV / Google TV oder **Fire TV mit Fire OS** (Android). Geräte mit *Vega OS* (z. B. einige Fire-TV-Modelle ab 2025) können keine APKs installieren.

Ohne Plugins funktioniert die App ganz normal, nur ohne die jeweiligen Zusatzfunktionen.

## Installation

Die App heißt auf dem Gerät **„Quallenkino“** (eigenes Symbol, eigenes Logo) und hat die eigene Paket-ID `de.drdothouse.jellyfintv`. Sie kann daher **neben** der offiziellen Jellyfin-App installiert sein. In Jellyfin (Dashboard, Jellyfin Remote) erscheint sie als Client „Quallenkino“.

> Name: Für einen Store-Eintrag „Quallenkino – für Jellyfin“. Die Bezeichnung „Jellyfin“ wird nur beschreibend verwendet; die App ist kein offizielles Jellyfin-Produkt.

### Fire TV

1. Einstellungen → Mein Fire TV → Entwickleroptionen → **Apps unbekannter Herkunft** für die App „Downloader“ erlauben (Entwickleroptionen erscheinen nach 7× Klick auf Einstellungen → Mein Fire TV → Info → Gerätename).
2. App **Downloader** aus dem Amazon-Appstore installieren.
3. In Downloader diese Adresse eingeben und installieren (zeigt immer auf die neueste Version):
   `https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/latest/download/quallenkino.apk`
4. „Quallenkino“ öffnen und mit dem eigenen Jellyfin-Konto anmelden.

### Android TV / Google TV (z. B. waipu.tv 4K Stick, Chromecast, Nvidia Shield)

1. Im Play Store des Sticks die App **Downloader** (von AFTVnews) installieren.
2. Einstellungen → Geräteeinstellungen → Sicherheit & Einschränkungen → **Unbekannte Quellen** → „Downloader“ erlauben.
3. In Downloader diese Adresse eingeben und installieren (zeigt immer auf die neueste Version):
   `https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/latest/download/quallenkino.apk`

Alternativ per ADB: `adb install quallenkino.apk`.

### Updates

Quallenkino aktualisiert sich selbst – ohne App-Store. Höchstens einmal am Tag sucht die App nach einer neuen Version; ist eine da, fragt sie beim Öffnen bzw. bei der Rückkehr in die App, ob sie installiert werden soll (dieselbe Version höchstens alle 12 Stunden); Android verlangt dabei immer eine Bestätigung – ganz ohne Tastendruck geht ein Update nicht; außerdem erscheint links in der Navigation unter den Einstellungen ein grüner Download-Knopf. Von Hand geht es unter **Einstellungen → Updates → „Nach Updates suchen“**. Bei einer neuen Version erscheinen die Änderungen; „Jetzt installieren“ lädt die APK aus den GitHub-Releases, prüft Prüfsumme und Signatur und startet die Installation. Einstellungen und Anmeldung bleiben erhalten.

Braucht eine neue Version ein neueres Android als das Gerät hat, bietet die App sie nicht an (ab 1.47.9; die Angabe steht als Zeile `Mindest-Android: API <n>` im Release) – das Gerät bleibt bei der letzten passenden Version. Stürzt die App zweimal hintereinander kurz nach dem Start ab, bietet schon der Startbildschirm „Nach Updates suchen“ an.

Einmalig nötig: Beim ersten Update fragt Quallenkino nach der Erlaubnis **„Unbekannte Apps installieren“** (Fire TV: **„Apps unbekannter Herkunft“**) und öffnet die passende Einstellung. Danach bestätigt man jede Installation mit einem Klick – das verlangt Android.

Alternativ geht ein Update weiterhin von Hand: die neue APK genauso installieren wie beim ersten Mal (solange sie mit demselben Schlüssel signiert ist).

## Startseite

Die Startseite ist im Kino-Stil aufgebaut: **Navigation am linken Rand** (Profil, Suche, Startseite, Anfragen „+“, TV-Programm, Einstellungen – mit „Links“ vom ersten Titel einer Reihe erreichbar), oben ein **großer Infobereich** mit dem Banner bzw. dem ausgewählten Titel mit Logo, Eckdaten und Beschreibung (das Logo nur über einem Hintergrundbild; zeigt das Banner ein Thumb mit eingebautem Titel, entfällt es – wie im Web) (abschaltbar unter Einstellungen → Startseite → Darstellung).

Die Zeilen der Startseite stehen in einer festen Reihenfolge und lassen sich unter **Einstellungen → Startseite** einzeln ein- und ausschalten (gespeichert auf dem Gerät):

1. Weiterschauen
2. Als Nächstes
3. Saison (z. B. Weihnachtsfilme – nur zur passenden Zeit) *
4. Empfohlene Filme für dich *
5. Empfohlene Serien für dich *
6. Momente (Neu diese Woche, Läuft heute im TV, Vor dem Kinostart …) *
7. Demnächst (Sonarr/Radarr) *
   - Entdecken: Demnächst im Kino, Neu dieses Jahr – Filme/Serien * (ab Plugin 12.54)
8. Filmreihen für dich *
9. Heute im TV für dich * (nur mit Live-TV-Zugriff; Titel und Schalter vom Server wie im Web)
10. Top 10 bei euch *
11. Welten (Marvel, Disney, Pixar …) – mit Handlungszeit-Liste vom Plugin (ab 12.55) auch „Chronologisch“ sortierbar; mit Jellyseerr (ab Plugin 12.60) auch fehlende Filme und Serien – abgedunkelt mit „Fehlt“, OK öffnet das Entdecken-Fenster mit „Anfragen …“ und Trailer; ab Plugin 12.61 mit eigenen Abschnitten wie bei Disney+ und persönlich sortierten fehlenden Titeln (mit Grund, „Alle anzeigen“)
12. Live-TV (TV-Programm, Aufnahmen, Läuft gerade; anfangs aus)
13. Kürzlich hinzugefügt
14. Genres (zufällige Titel, bei jedem Öffnen neu gemischt)
15. Weiterhören (anfangs aus)
16. Aktive Aufnahmen (anfangs aus)
17. Apps (anfangs aus)
18. Gerät (anfangs aus)
19. Meine Medien (Bibliotheken; ab 1.36.3 anfangs aus wie im Web – die Bibliotheken sind über die Seitenleiste erreichbar)

Ganz unten führt **„Alle Titel durchstöbern“** (ab 1.47.0) zu allen Filmen und Serien: Banner-Karten, oben der große Infobereich zum ausgewählten Titel, Filter Filme/Serien und Sortierung A–Z, neu hinzugefügt, Erscheinungsjahr oder Bewertung – gleich wie in der webOS-App und im Web.

\* benötigt das Server-Plugin „Local Recommendations“ (Top 10 über alle Benutzer ab 12.6.0); ohne Plugin bleiben die Zeilen unsichtbar bzw. Top 10 zählt nur, was die App selbst sehen darf. Gesehene Titel verschwinden nach dem Anschauen.

Die normalen Startseiten-Einstellungen der Jellyfin-Weboberfläche („Startseitenabschnitte“) gelten für Quallenkino nicht mehr.

## Bedienung per Handy

Die App lässt sich komplett über Jellyfin fernsteuern, z. B. mit **[Jellyfin Remote](https://github.com/DrdotHouse2106/Quallenkino-Fernbedienung)** – ohne Einrichtung auf dem Stick. Einfach in Jellyfin Remote das Gerät „Quallenkino“ wählen.

| Befehl aus Jellyfin Remote | Wirkung in der App |
|---|---|
| Hoch / Runter / Links / Rechts, OK | wie das Steuerkreuz der Fernbedienung (überall: Startseite, Details, Player, Dialoge) |
| Zurück | Zurück-Taste |
| Home | Startseite der App |
| Bildschirmmenü | Menü-Taste (im Live-TV: TV-Programm) |
| Suche / Texteingabe | öffnet die Suche mit dem eingegebenen Begriff |
| Einstellungen, TV-Programm | öffnet die Seite direkt |
| Play/Pause, Spulen, Stopp, Lautstärke, Stumm | wie in der offiziellen App |

Hinweise:
- Die Befehle wirken, solange „Quallenkino“ auf dem Fernseher im Vordergrund ist. Startet man darüber eine andere App (z. B. Netflix), wird diese mit der normalen Fernbedienung bedient.
- Jellyfin Remote zeigt für „Quallenkino“ zusätzlich Knöpfe für die Bereiche der App (Bibliotheken, Live-TV, TV-Programm, Aufnahmen, Suche, Einstellungen), die installierten Apps des Fernsehers und dessen Einstellungen (WLAN, Bluetooth, Bild, Ton).
- Die Fire-TV-App bzw. Google-TV-App auf dem Handy funktioniert natürlich weiterhin.

## Probleme und Lösungen

Hürden, auf die wir selbst gestoßen sind – jeweils mit Symptom, Ursache und Lösung.

**Altes Gerät (z. B. Android 5) bekommt eine neue Version nicht angeboten**
- *Ursache:* Die neue Version verlangt ein neueres Android. Ab 1.47.9 liest das Selbst-Update die Zeile `Mindest-Android: API <n>` aus dem Release und bietet die Version dann nicht an; „Nach Updates suchen“ nennt den Grund. Versionen vor 1.47.9 kennen die Angabe nicht – sie würden die Version anbieten, und die Installation schlüge fehl.
- *Lösung:* Nichts zu tun, das Gerät bleibt bei der letzten passenden Version. Wichtig für uns: Vor einer Version mit höherem Mindest-Android muss 1.47.9 (oder neuer) auf den alten Geräten angekommen sein.

**Angezeigt wird „Deutsch“, zu hören ist eine andere Sprache (z. B. Japanisch)**
- *Ursache:* Die Datei markiert eine andere Tonspur als „Standard“. Bis 1.47.9 setzte die App die gewünschte Spur bei Direktwiedergabe nur in der Anzeige, der Player blieb auf der Standard-Spur.
- *Lösung:* Ab 1.47.10 behoben. Mit älteren Versionen: im Player einmal eine andere Sprache und wieder zurück wählen.

**Live-TV: Wie nehme ich eine Sendung auf, und wo finde ich Aufnahmen?**
- *Ursache:* In der TV-Übersicht startet OK auf einer laufenden Sendung die Wiedergabe, das Aufnahme-Menü kommt erst mit **langem Druck auf OK**. Bei künftigen Sendungen öffnet schon kurzes OK das Menü. Die Aufnahmen-Ansicht war bis 1.47.9 nur über die Startseiten-Zeile „Live-TV“ erreichbar, die als Vorgabe aus ist.
- *Lösung:* Sendung in der TV-Übersicht wählen, OK lange drücken → „Aufnehmen“ bzw. „Serie aufnehmen“. Während Live-TV läuft, gibt es im Player den Knopf „Aufnehmen“. Ab 1.47.10 führt „Aufnahmen“ in der Seitenleiste zu den Aufnahmen und geplanten Aufnahmen, ab 1.48.1 sitzt der Knopf (roter Punkt) oben rechts in der TV-Übersicht neben Datum, Filter und Einstellungen. Aufnehmen dürfen nur Benutzer, denen in Jellyfin die Verwaltung von Live-TV-Aufnahmen erlaubt ist.

**Wiedergabe bleibt nach etwa 10 Sekunden hängen, nach ein bis zwei Minuten geht es (nur mit Untertiteln)**
- *Ursache:* Beim ersten Abspielen zieht der Server die Untertitel aus der Datei. Bis sie da sind, lädt die Player-Bibliothek kein weiteres Video.
- *Lösung:* Ab 1.49.0 behoben. Mit älteren Versionen: kurz warten und neu starten oder die Untertitel ausschalten.

**Folge startet immer am Anfang, Spulen springt zurück auf 0 (nur manche MKV-Dateien)**
- *Ursache:* Das Inhaltsverzeichnis am Dateianfang verweist nur auf ein zweites Verzeichnis am Dateiende. Erst dort steht der Sprung-Index (Cues). Das ist häufig bei mkvmerge mit eingebetteten Schriften, etwa bei Anime. Die Player-Bibliothek folgt diesem Verweis nicht und hält die Datei für nicht spulbar.
- *Lösung:* Ab 1.48.1 liest der Player das zweite Verzeichnis selbst. Mit älteren Versionen hilft nur, die Datei vom Server umwandeln zu lassen (Bitrate in der App senken).

**Eine pausierte Folge wird in Jellyfin stundenlang als „läuft“ angezeigt**
- *Ursache:* Der Stick ging bei pausierter Wiedergabe in den Standby (z. B. Fernseher aus). Bis 1.47.9 lief die 30-Minuten-Grenze für Pausen dort nicht weiter, die App meldete die Pause weiter an den Server.
- *Lösung:* Ab 1.47.10 behoben: Nach 30 Minuten Pause, auch im Standby, endet die Wiedergabe, der Fortschritt bleibt gespeichert. Mit älteren Versionen: die App am Stick einmal öffnen und die Wiedergabe beenden.

**App stürzt gleich nach dem Start ab – man kommt nicht mehr in die Einstellungen**
- *Lösung:* Ab 1.47.9 zählt die App Abstürze in der ersten Minute. Nach dem zweiten bietet der Startbildschirm „Nach Updates suchen“ an (nicht in der Amazon-Fassung, dort aktualisiert der Store). Sonst wie bisher: neue APK über Downloader installieren.

**Release-Lauf bricht ab: „Release v… gibt es schon“ oder „Version … ist nicht neuer“**
- *Ursache:* Ab 1.47.9 überschreibt der Workflow kein vorhandenes Release mehr (früher stillschweigend) und prüft vorher Version und Änderungsprotokoll.
- *Lösung:* `tv-client-version.txt` erhöhen, in `CHANGELOG-TV.md` einen Abschnitt `## <Version> – <Datum>` ergänzen, pushen, dann erst Tag bzw. Release-Lauf.

**Actions: „Mindest-Android der APK nicht lesbar“**
- *Ursache:* `aapt2 dump badging` nennt die Zeile `minSdkVersion:'21'`, das ältere `aapt` nannte sie `sdkVersion:'21'`. Der Workflow liest beide Schreibweisen.

**Unit-Tests: `initializationError` bei `--tests '*Name'`**
- *Ursache:* Kotest kommt mit Platzhaltern im Gradle-Filter nicht zurecht.
- *Lösung:* Ganze Reihe laufen lassen (`./gradlew :app:testGithubDebugUnitTest`) oder die Klasse voll ausschreiben (`--tests 'org.jellyfin.androidtv.tvclient.SelfUpdateTests'`).

**„Nach Updates suchen“ findet keine neue Version (1.44.1 bis 1.47.0)**
- *Ursache:* Ein Fehler in der Sicherheitsprüfung von 1.44.1: Die App ließ nur Antworten von den Download-Hosts zu und lehnte damit die Antwort der GitHub-API ab, über die sie nach neuen Versionen fragt. Jede Prüfung scheiterte (in den Einstellungen „Update fehlgeschlagen“). Die kurze Umbenennung des Repos (13.–16.11.) kam noch dazu.
- *Lösung:* Ab 1.47.1 behoben. Geräte mit 1.44.1 bis 1.47.0 einmal von Hand aktualisieren – in Downloader `https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/latest/download/quallenkino.apk` eingeben und installieren (Einstellungen und Anmeldung bleiben erhalten). Danach aktualisiert sich die App wieder selbst. Die Fassung aus dem Amazon Appstore ist nicht betroffen.

**Nach dem Einschalten Profil gewählt – kurz weg, dann wieder „Wer schaut gerade?“**
- *Ursache (bis 1.47.7):* Direkt nach dem Einschalten des Fernsehers ist das Netz oft noch nicht bereit. Die erste Anfrage an den Server scheiterte, und die App verwarf die Profilwahl.
- *Lösung (ab 1.47.8):* Bei Netzproblemen versucht die App es bis zu etwa 15 Sekunden lang weiter (Ladekreis), notfalls über die normale statt der Heimnetz-Adresse.

**Bild friert ein, Ton läuft weiter (z. B. AV1 auf dem waipu.tv Stick)**
- *Ursache:* Der Bild-Decoder mancher Sticks bleibt nach dem Start oder einem Sprung gelegentlich stehen, ohne Fehlermeldung; neu geladen läuft derselbe Titel.
- *Lösung (ab 1.47.7 automatisch):* Nach 6 Sekunden ohne neues Bild lädt die App an derselben Stelle frisch. Friert es beim selben Titel noch einmal ein, wandelt der Server das Bild um.

**Film hängt beim Fortsetzen (Ladekreis, Bild steht, keine Fehlermeldung)**
- *Ursache:* Meist MP4-Dateien, deren Inhaltsverzeichnis („moov“) am Dateiende steht (nicht „faststart“). Beim Fortsetzen muss der Player erst das Dateiende holen und dann mitten in die Datei springen; über eine Internet-Adresse bzw. einen Proxy kommt das manchmal nie an.
- *Lösung (automatisch, ab 1.47.6):* Steht die Wiedergabe 20 Sekunden still, obwohl genug gepuffert ist (der Decoder des Sticks läuft mit diesem Datenstrom nicht an), startet die App an derselben Stelle neu und lässt den Server das Bild umwandeln – kurzer Hinweis „Die Wiedergabe hing …“. Ist der Puffer leer, startet sie umgepackt über den Server neu. Ein Test auf einem anderen Gerät zeigt, ob es am Stick liegt. Zu Hause hilft außerdem die **Heimnetz-Adresse** (Einstellungen → Heimnetz, z. B. `http://192.168.1.10:8096`): Dann spricht der Stick direkt mit dem Server statt über das Internet. Dauerhaft beheben lässt es sich auf dem Server durch verlustfreies Umpacken mit faststart (`ffmpeg -i film.mp4 -c copy -movflags +faststart neu.mp4`).

**Film bricht immer wieder ab oder bleibt stumm – Problem melden**
- *Ab 1.46.0:* Wird ein Film oder eine Folge zweimal nach wenigen Minuten beendet (oder bricht mit Player-Fehler ab), fragt Quallenkino beim nächsten Start: „Ups, gab es hier ein technisches Problem?“. **„Melden“** schickt einen Bericht an den eigenen Jellyfin-Server (Gerät, Ton- und Untertitelspur, Direktwiedergabe oder Umwandlung, erkannter Ton-Ausgang, Fehlermeldung, letzte Log-Zeilen – ohne Zugangsdaten), „Nein, passt“ fragt für diesen Titel nicht mehr. Jederzeit geht es im Player über **„Problem melden“** (weitere Knöpfe).
- *Ab 1.49.0 zusätzlich automatisch:* Zu jedem angezeigten Player-Fehler legt die App ein Protokoll auf dem Jellyfin-Server ab: **Dashboard → Protokolle**, Dateien `upload_Quallenkino_…`, zweite Zeile „Player-Fehler angezeigt“. Kein Plugin nötig. Fehlt es, prüfen: „Fehlerhinweise an den Server senden“ in der App, „Client-Protokolle hochladen“ auf dem Server (`AllowClientLogUpload`). Höchstens 10 je Stunde.
- *Voraussetzung für „Melden“:* Plugin Local Recommendations ab 12.63. Die Berichte stehen dort im Reiter „Problemberichte“ zum Abarbeiten (offen/erledigt).
- *Bleibt nur der Ton weg:* zuerst „Kein Ton?“ im Player (siehe „Bild ja, Ton nein“).

**Kachel auf dem Fire TV nur mit kleinem Symbol und grauem Rand**
- *Ursache:* Das breite Banner (320×180 und andere Dichten in `mipmap-*`) war nur am `<application>` gesetzt. Der Fire-TV-Startbildschirm nimmt bei per APK installierten Apps das Banner der Launcher-Activity und zeigt sonst das quadratische App-Symbol auf grauem Grund. Die Fassung aus dem Amazon Appstore zeigt ohnehin die Kachel aus dem Store-Eintrag.
- *Lösung (ab 1.45.1):* `android:banner` steht zusätzlich direkt an der Launcher-Activity (`StartupActivity` mit `LEANBACK_LAUNCHER`). Nach dem Update kann es dauern, bis Fire TV die Kachel neu lädt; notfalls den Stick neu starten.

**Bild ja, Ton nein (Dolby Digital Plus / E-AC3, 5.1 und 7.1)**
- *Symptom:* Film läuft, aber es bleibt still – vor allem bei E-AC3 in 5.1/7.1, auch wenn der Server nur das Bild umwandelt (z. B. AV1-HDR → H.264). Manchmal bricht die Wiedergabe ab. Auf dem Server keine Fehler.
- *Ursache (bis 1.44.x):* Die App meldete E-AC3 und Mehrkanal pauschal als abspielbar. Fire-TV-Stick → HDMI → Fernseher machen daraus aber nicht immer etwas Hörbares (Fernseher ohne E-AC3, Ausgang nur Stereo). Die offizielle Jellyfin-App verhält sich genauso.
- *Lösung (ab 1.45.0 automatisch):* Bei jedem Wiedergabestart prüft Quallenkino den Ausgang (HDMI, Bluetooth …): Was durchgereicht werden kann (AC3, E-AC3, TrueHD, DTS) und wie viele Kanäle er schafft. Dolby und Mehrkanal laufen nur direkt, wenn sie hörbar ankommen – sonst wandelt der Server nur den Ton in AAC Stereo um, das Bild bleibt unangetastet. Mit Soundbar oder AV-Receiver wird E-AC3 weiter durchgereicht.
- *Wenn es trotzdem still bleibt:* Im Player **„Kein Ton?“** drücken. Der Film startet an derselben Stelle mit Stereo-Ton neu; Quallenkino merkt sich das dauerhaft für dieses Gerät und diesen Ausgang (auch nach einem Neustart). Zurück: Einstellungen → **Ton** → „Automatisch“ erneut wählen. Für AV-Receiver gibt es dort „Durchreichen erzwingen“, für Problemfälle „Immer Stereo“.
- *Fehlersuche:* Unter Einstellungen → Ton steht, was erkannt und gemeldet wurde, z. B. „HDMI, Passthrough: AC3, E-AC3; max. 6 Kanäle“. Dieselbe Zeile steht im App-Log und – wenn „Fehlerhinweise an den Server senden“ an ist – im Client-Log des Servers.

**Fassung aus dem Amazon Appstore meldet ein Update**
- *Stand:* Im Store liegt die Amazon-Fassung (bis 1.44.x: 1.36.1). Sie enthält keinen Update-Code und keine Update-Meldung, das ist an der APK nachgeprüft. Eine Meldung „Update verfügbar“ kommt nur aus der GitHub-Fassung. Steht sie auf einem Fire TV, wurde dort zusätzlich oder stattdessen die APK von GitHub installiert (z. B. per Downloader).
- *Ab 1.45.0:* Die GitHub-Fassung bietet Updates außerdem nur noch an, wenn sie mit dem GitHub-Schlüssel signiert ist (Amazon signiert seine Fassung neu). Der Build schlägt fehl, wenn die Amazon-Fassung Update-Code enthält, und in den Store wird automatisch nur die Amazon-APK hochgeladen.
- *Prüfen:* Einstellungen → Apps → Quallenkino zeigt die Version; Einstellungen → Updates in Quallenkino zeigt bei der Store-Fassung „Aus einem App-Store installiert“.

**Film stockt, Ton nur Stereo, Untertitel ins Bild eingebrannt**
- *Ursache:* „Audioausgabe: Zu Stereo heruntermischen“ oder „Dolby Digital durchreichen: Aus“. Dann darf der Ton nicht direkt laufen, der Server rechnet um. Bild-Untertitel (PGS) lassen sich in den umgerechneten Stream nicht einbetten und werden eingebrannt – dafür muss der Server auch das Video neu kodieren.
- *Lösung:* In den Einstellungen unter Ton „Audioausgabe: Direkt“ und „Dolby Digital durchreichen: An“ (ab 1.30.4 direkt dort; 1.30.5 hat beides einmalig zurückgesetzt).

**HDR-Film ist zu dunkel und blass**
- *Ursache (bis 1.36.8):* Die App spielte HDR direkt ab, sobald der Stick es dekodieren konnte – auch wenn der Fernseher kein HDR kann.
- *Lösung (ab 1.37.0 automatisch):* Die App fragt den Bildschirm, welche HDR-Arten er zeigen kann; den Rest wandelt der Server nach SDR um (dafür muss auf dem Server Tonemapping eingerichtet sein). Von Hand: Schnelleinstellungen → „HDR: Immer umwandeln“.

**Film mit DTS- oder TrueHD-Ton bleibt stumm**
- *Ursache:* Manche Sticks melden DTS-Decoder oder DTS-Durchreichen, geben aber keinen Ton aus (z. B. wenn ihr HDMI-Ausgang fest auf Dolby Digital steht).
- *Lösung (ab 1.30.2 automatisch):* Nimmt der Ausgang DTS an (AV-Receiver), wird durchgereicht; sonst dekodiert die App selbst (eingebautes FFmpeg, 5.1 bleibt erhalten); erst als letzter Ausweg rechnet der Server in Dolby Digital um. Bleibt es trotzdem stumm: Einstellungen → Ton → „DTS und TrueHD durchreichen: Aus“ (dann rechnet immer der Server um).

**Erzwungene Untertitel („Forced“) werden nicht erkannt oder nicht automatisch gewählt**
- *Ursache:* Viele MKV-Dateien nennen die Spur „Forced“, setzen aber das Forced-Flag nicht.
- *Lösung:* Ab 1.30.3 erkennt die App solche Spuren auch am Namen („Forced“, „erzwungen“, „nur fremdsprachige“). Wer es in der Datei korrigieren will: `mkvpropedit datei.mkv --edit track:sN --set flag-forced=1` (N = Nummer der Untertitelspur), danach in Jellyfin die Metadaten des Titels aktualisieren. *Achtung:* Viele Dateien auf einmal zu ändern, löst ein Neueinlesen in Jellyfin und in Sonarr/Radarr aus – besser gestaffelt.

**Schauspielerseite zeigt nur Titel aus der eigenen Bibliothek**
- *Ursache:* Die weiteren Filme und Serien einer Person kommen aus Jellyseerr (Filmografie von TMDb). Fehlt eine Voraussetzung, zeigt die App nur, was auf dem Server liegt.
- *Voraussetzungen:* Quallenkino ab 1.30.1; auf dem Server das Plugin [Jellyfin Enhanced](https://github.com/n00bcodr/Jellyfin-Enhanced) mit eingerichteter Jellyseerr-Anbindung; in der App „Jellyseerr“ eingeschaltet (Einstellungen); die Person hat in Jellyfin eine TMDb-Id (Metadaten aus TMDb – sonst bei der Person „Metadaten aktualisieren“).
- *Ergebnis:* Oben „In deiner Bibliothek“, darunter „Weitere Filme“ und „Weitere Serien“ mit Stand und Anfrage-Knopf.

**Heimnetz-Adresse wird plötzlich nicht mehr genutzt**
- *Ursache:* Hat der Server den Identitätsnachweis einmal erbracht, wird ein späteres „unbekannt“ (z. B. nach Neuinstallation des Plugins) aus Sicherheitsgründen abgelehnt.
- *Lösung:* Einstellungen → Heimnetz → Adresse erneut speichern.

**Wechsel zwischen Amazon-Appstore-Version und direkt installierter APK**
- *Ursache:* Die Fassung aus dem Amazon Appstore ist von Amazon signiert, die APK von GitHub mit dem eigenen Schlüssel. Android behandelt das als verschiedene Herkunft und lehnt die Installation über die jeweils andere ab. Die Store-Fassung bekommt ihre Updates nur über den Store (die Store-Fassung enthält kein Selbst-Update) und kann einige Tage hinter den GitHub-Releases liegen.
- *Lösung:* Für einen Wechsel erst deinstallieren, dann die andere Fassung installieren. **Dabei gehen die Einstellungen der App verloren** (Server, Anmeldung, Heimnetz-Adresse, Ton- und Untertitel-Einstellungen) – danach einmal neu anmelden und einstellen.

**Trailer-Ton läuft weiter, obwohl Quallenkino im Hintergrund ist**
- *Ursache (bis 1.30.7):* Das Banner wechselte auch im Hintergrund weiter (nach HOME oder unter dem System-Bildschirmschoner), und der Trailer des nächsten Titels startete, ohne zu prüfen, ob die App sichtbar ist.
- *Lösung:* Ab 1.30.8 spielen Trailer nur, solange Quallenkino im Vordergrund ist, und setzen beim Zurückkehren fort. Bis zum Update: Quallenkino mit „Zurück“ beenden statt mit HOME verlassen.

**Gerät bleibt auf einer alten Version stehen**
- *Ursache:* Bis 1.30.6 suchte die App nur beim Kaltstart nach Updates – Fernseher-Apps bleiben aber oft tagelang im Speicher. Außerdem braucht jedes Update eine Bestätigung („Jetzt installieren“ und der Android-Installationsdialog). Aus dem Amazon Appstore installierte Fassungen aktualisieren sich nur über den Store.
- *Lösung:* Einmal Einstellungen → Updates → „Nach Updates suchen“ und bestätigen (oder die APK neu installieren). Ab 1.30.7 prüft die App auch bei jeder Rückkehr in die App.

**Update lässt sich nicht installieren**
- *Ursache:* Android fragt einmalig nach der Erlaubnis „Unbekannte Apps installieren“ (Fire TV: „Apps unbekannter Herkunft“) für Quallenkino.
- *Lösung:* Erlaubnis im angezeigten Dialog erteilen. Ist eine Version mit anderem Schlüssel installiert (z. B. selbst gebaut), lehnt Android das Update ab – dann einmal deinstallieren.

## Selbst bauen (GitHub Actions)

Gebaut wird automatisch mit dem Workflow [`TV-Client / Build`](.github/workflows/tv-client-build.yaml):

- **Push auf `main`** → Tests und APK als Artefakt im Workflow-Lauf (Version aus `tv-client-version.txt`). Reine Doku-Änderungen (`*.md`, Store-Texte) lösen keinen Build aus; ein neuer Push bricht den noch laufenden Build desselben Zweigs ab.
- **Pull Request** → Tests und Debug-APK, ohne Signatur-Secrets.
- **Tag `v*`** (z. B. `v1.0.1`) → zusätzlich ein GitHub-Release mit der APK (und das App-Bundle der Amazon-Fassung).
- **Release ohne Tag:** Actions → „TV-Client / Build“ → *Run workflow* → Haken bei „GitHub-Release … anlegen“ → legt das Release `v{Version aus tv-client-version.txt}` an.

Vor einem Release prüft der Lauf ([`tv-release-check.sh`](.github/scripts/tv-release-check.sh)): Die Version entspricht `tv-client-version.txt`, `CHANGELOG-TV.md` hat einen Abschnitt dafür, sie ist neuer als das neueste Release, und das Release gibt es noch nicht. Sonst bricht er mit einer klaren Meldung ab – ein vorhandenes Release wird nie überschrieben. In die Release-Notizen schreibt er die Zeile `Mindest-Android: API <n>` (aus der fertigen APK gelesen); das Selbst-Update richtet sich danach.

### Amazon Appstore (automatisch)

Der Workflow [`Amazon / Veröffentlichen`](.github/workflows/amazon-publish.yaml) lädt die Amazon-Fassung aus dem GitHub-Release über die **Amazon Appstore App Submission API** hoch: Edit anlegen (oder offenes Edit weiterverwenden) → APK ersetzen → Versionshinweise aus `CHANGELOG-TV.md` (Deutsch; andere Sprachen: kurzer englischer Hinweis) → prüfen → einreichen.

- **Automatisch** nach jedem erfolgreichen Build, der ein Release angelegt hat (Tag `v*` oder „Release anlegen“) – aber erst, wenn die Repository-Variable `AMAZON_AUTO_SUBMIT` = `true` ist.
- **Täglich nachreichen:** Prüft Amazon beim Release noch die vorige Version, wird übersprungen; ein täglicher Lauf (06:17 UTC) reicht dann die neueste Version ein, sobald Amazon frei ist. Ist sie schon live, passiert nichts.
- **Von Hand:** Actions → „Amazon / Veröffentlichen“ → *Run workflow* → Tag (leer = neuestes Release). Ohne Haken bei „Einreichen“ wird das Edit nur vorbereitet und geprüft – dann in der Developer-Konsole ansehen und dort einreichen oder verwerfen.

Einmalig in der [Amazon-Developer-Konsole](https://developer.amazon.com/):
1. *Apps & Services → API Access* → bei „App Submission API“ ein **Security Profile** anlegen (oder ein vorhandenes zuordnen).
2. Im Security Profile unter *Web Settings* **Client ID** und **Client Secret** ablesen.
3. Die **App-ID** der App (beginnt mit `amzn1.devportal.mobileapp.`) steht in der App-Übersicht bzw. in der Adresse der App-Seite.

GitHub-Secrets (*Settings → Secrets and variables → Actions*): `AMAZON_CLIENT_ID`, `AMAZON_CLIENT_SECRET`, `AMAZON_APP_ID`. Variable (Reiter *Variables*): `AMAZON_AUTO_SUBMIT` = `true`, sobald die erste Einreichung geprüft ist.

Signatur: Die Amazon-Fassung wird mit demselben Schlüssel wie die GitHub-Fassung gebaut; Amazon signiert sie für den Store mit dem eigenen, app-spezifischen Schlüssel neu.

### Signatur einrichten (einmalig)

Damit Updates über die installierte App gespielt werden können, muss jede APK mit **demselben Schlüssel** signiert sein. Dafür im Repository unter *Settings → Secrets and variables → Actions* vier Secrets anlegen:

| Secret | Inhalt |
|---|---|
| `KEYSTORE` | Keystore-Datei als Base64 (eine Zeile) |
| `KEYSTORE_PASSWORD` | Passwort des Keystores |
| `KEY_ALIAS` | Alias des Schlüssels |
| `KEY_PASSWORD` | Passwort des Schlüssels |

Eigenen Schlüssel erzeugen (Java nötig):

```
keytool -genkeypair -keystore jellyfin-tv.jks -storetype PKCS12 -alias jellyfintv -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 jellyfin-tv.jks > KEYSTORE.txt
```

Ohne diese Secrets baut der Workflow nur eine Debug-APK („Quallenkino Debug“), deren Signatur sich bei jedem Lauf ändert. **Den Keystore niemals ins Repository hochladen.**

## Update auf eine neue Version der offiziellen App

Das Repository enthält die Git-Historie der offiziellen App, Updates lassen sich daher einspielen:

```
git remote add upstream https://github.com/jellyfin/jellyfin-androidtv.git
git fetch upstream --tags
git merge <Tag>             # gewünschte offizielle Version, z. B. v0.20.3
# Konflikte lösen, bauen und testen, dann tv-client-version.txt erhöhen, CHANGELOG-TV.md ergänzen, pushen
```

Ein Update ist **keine Kleinigkeit mehr**: Der eigene Code liegt zwar fast ganz in eigenen Dateien (`app/src/main/java/org/jellyfin/androidtv/tvclient/`, `app/src/github/`, `app/src/amazon/`, `app/src/tvclient/res/`, `strings_localrecs.xml`, `strings_tvclient.xml`), hängt aber an vielen Stellen in Dateien der offiziellen App – markiert mit „Jellyfin-TV-Client“. Die meisten Konflikte entstehen dort:

| Bereich | Dateien der offiziellen App mit eigenen Einhängepunkten |
|---|---|
| Build | `app/build.gradle.kts` (Paket-ID, Name, Fassungen `github`/`amazon`, libass), `gradle/libs.versions.toml` |
| Startseite | `ui/home/HomeRowsFragment.kt`, `ui/home/HomeFragmentHelper.kt`, `ui/preference/screen/HomePreferencesScreen.kt`, `constant/HomeSectionType.kt`, `constant/QueryType.kt`, `ui/itemhandling/ItemRowAdapter.java` |
| Wiedergabe | `ui/playback/PlaybackController.java`, `ui/playback/VideoManager.java`, `ui/playback/overlay/CustomPlaybackTransportControlGlue.java`, `ui/playback/stillwatching/StillWatchingFragment.kt` |
| Start, Anmeldung, Einstellungen | `ui/startup/StartupActivity.kt`, `ui/browsing/MainActivity.kt`, `preference/UserPreferences.kt`, `di/AppModule.kt` |
| Fernsteuerung | `data/eventhandling/SocketHandler.kt` |

Die vollständige Liste liefert Git: `git diff --stat <Tag der Basis> HEAD -- app/src/main ':!app/src/main/java/org/jellyfin/androidtv/tvclient'`.

Die Workflows der offiziellen App (`app-build`, `app-test`, `app-publish`, `repo-stale`, `repo-merge-conflict`) und `renovate.json` gibt es hier nicht mehr – bei einem Merge gelöscht lassen. Gebaut und getestet wird nur mit „TV-Client / Build“.

## Apps und Gerät

Am Ende der Startseite stehen zwei Zeilen (abschaltbar unter Einstellungen → Startseite):

- **Apps** – alle installierten Apps des Fernsehers (YouTube, Netflix, Mediatheken …) zum direkten Starten.
- **Gerät** – Abkürzungen zu WLAN, Bluetooth & Fernbedienungen, Bild, Ton und allen Einstellungen (was das Gerät nicht anbietet, wird ausgeblendet).

Damit Jellyfin Remote dieselben Apps als Knöpfe zeigen kann, legt die App die Liste beim Öffnen der Startseite in den Anzeige-Einstellungen des Benutzers auf dem Jellyfin-Server ab (`DisplayPreferences` `tvclient-device-{DeviceId}`, Client `tvclient`). Befehle vom Handy kommen als `SendString`:

| Text | Wirkung |
|---|---|
| `tvclient:app:{paketname}` | App starten, z. B. `tvclient:app:com.netflix.ninja` |
| `tvclient:settings:{wifi\|bluetooth\|display\|sound\|all}` | Einstellungen öffnen |
| `tvclient:open:{home\|search\|guide\|recordings\|schedule\|settings}` | Bereich der App öffnen |

## Geplant

- Optionaler **Startbildschirm-Modus** (Launcher) für Android TV / Google TV. Auf Fire TV lässt Amazon keinen fremden Startbildschirm zu.

## Datenschutz

Siehe [Datenschutzerklärung](PRIVACY.md) ([English](PRIVACY.en.md)). Kurz: keine Werbung, kein Tracking, keine Daten an den Entwickler – die App spricht nur mit dem eigenen Jellyfin-Server.

## Datenquellen

Daten und Bilder: [TMDB](https://www.themoviedb.org). Dieses Produkt nutzt die TMDB-API, ist aber nicht von TMDB unterstützt oder zertifiziert.

## Unterstützen

Die Entwicklung kostet Zeit und Geld (Server, Testgeräte, KI-Werkzeuge). Wenn dir das Projekt gefällt, freue ich mich über eine kleine Spende:

[![Spenden via PayPal](https://img.shields.io/badge/Spenden-PayPal-0070ba?logo=paypal&logoColor=white)](https://paypal.me/DrdotHouse)

### 🎮 Auch eine Zocker-Ader?

Dann ist vielleicht mein anderes Projekt genau das Richtige für dich: **[ZockerDB](https://zockerdb.de)** –
deine Spielesammlung an einem Platz. Spiele, Konsolen und Zubehör erfassen (auch per Barcode-Scan mit
dem Handy), bewerten und verwalten, mit Preisverlauf, Editionen und PAL/USK-Angaben. Direkt auf
[zockerdb.de](https://zockerdb.de) nutzen oder als [ZockerDB Basis](https://github.com/DrdotHouse2106/ZockerDBBasis) auf dem eigenen Server hosten.

## Lizenz

GPL v2, wie die offizielle App (siehe [LICENSE](LICENSE)). Für ASS/SSA-Untertitel enthält die App einen Eigenbau von [libass-android](https://github.com/peerless2012/libass-android) (MIT) mit [libass](https://github.com/libass/libass) 0.17.5 (ISC), [FreeType](https://freetype.org) 2.14.3 (FreeType-Lizenz), [HarfBuzz](https://github.com/harfbuzz/harfbuzz) 11.3.3 (MIT), [FriBidi](https://github.com/fribidi/fribidi) 1.0.18 (LGPL-2.1), [fontconfig](https://www.freedesktop.org/wiki/Software/fontconfig/) (MIT-artig), [expat](https://libexpat.github.io) 2.7.1 (MIT) und [libunibreak](https://github.com/adah1972/libunibreak) 6.1 (zlib) – Bauweise und gepinnte Stände in [third_party/libass-android](third_party/libass-android).
