<p align="center"><img src="server/src/main/resources/web/icon-512.png" width="112" alt="Kino logo"></p>

# Kino

**Watch the films on your Android phone, or on an SSD plugged into it, on any other device. Nothing is copied, and the other device only needs a browser.**

<p align="center"><a href="https://github.com/aetemsy/Kino/releases/latest/download/Kino.apk"><img src="docs/download.svg" width="300" alt="Download Kino.apk"></a><br>Android 12 or newer · <a href="https://github.com/aetemsy/Kino/releases">all versions</a></p>

**English** · [Deutsch](#deutsch)

Kino turns an Android phone into a small private streaming server for your own films. Tap one button, scan a QR code with a tablet,
phone or computer, and start watching. The film stays where it is and is streamed over your own Wi-Fi or the phone's hotspot. There is
no account, no cloud and no internet connection involved.

It was made as a simpler alternative to running an FTP server on the phone: one clear screen instead of a page of server settings, and a
player that is built for long films, pauses and shaky Wi-Fi.

![The Kino app: off, ready, playing, and settings](docs/app-en.png)

![Kino in the browser of the other device](docs/web-en.png)

### Features

**Watching**
- Works in the browser of a tablet, phone or computer
- Thumbnails, search, folders, and episodes in natural order (2 before 10)
- *Continue watching* remembers where you stopped, and the next film in the folder is offered at the end
- Subtitles from SRT, VTT, ASS and SSA files, including older files with broken umlauts
- After a Wi-Fi dropout the player reconnects by itself and carries on at the same position
- Films the browser can't play are handed to a video app such as VLC, without downloading them

**Sharing**
- Share all videos on the device, single folders, or a whole SSD or USB drive
- A drive can be unplugged and plugged back in without setting it up again
- The address stays the same: `kino.local:8080`
- Quick Settings tile, and automatic switch-off after 120 idle minutes (adjustable)
- WebDAV access for video apps that support it

**Design**
- Material 3 Expressive with your wallpaper colours, in the app and in the browser
- Light and dark theme, English and German

### Getting started

You need a phone with Android 12 or newer.

1. On the phone, download **[Kino.apk](https://github.com/aetemsy/Kino/releases/latest/download/Kino.apk)** and open it. Android asks once whether your browser may install apps, and may warn about an unknown developer.
2. Open Kino and choose what to share: turn on **Videos on this device**, or tap **Add folder or SSD**.
3. Tap the big shape. Kino is now on.
4. Tap **QR code** and scan it with the other device. You are signed in right away. Or open the address shown in the app and type the password.

Both devices must be on the same Wi-Fi. Without Wi-Fi, turn on the phone's hotspot and connect the other device to it.

### What plays where?

| File | Playback |
|---|---|
| MP4, M4V, MOV with H.264 | directly in the browser |
| HEVC, WebM, MKV | in the browser if it supports the format |
| AVI, TS, WMV, FLV, MPG and others | usually in a video app |

Kino does not convert films, so the playing device has to support the format. If the browser can't play a film, Kino offers what fits the device:

| Device | Kino offers |
|---|---|
| iPhone, iPad | VLC or Infuse |
| Android | any installed video app |
| Mac | a playlist for VLC, or Infuse |
| Windows, Linux | a playlist for VLC |

Apps with WebDAV support can also connect to `http://kino.local:8080/dav`. Any user name works; the password is the one from Kino.

**Subtitles** are found when they sit next to the film and are named after it, for example `Film.srt` or `Film.en.srt`. For this, share the
**folder**: with *Videos on this device*, Android doesn't let apps see subtitle files.

### If something doesn't work

- **Playback stops when the screen is off:** allow background use when Kino asks for it.
- **Playback stutters:** turn on **Cinema mode**. The screen stays on but black, because newer Android versions may otherwise not keep the Wi-Fi at full power.
- **`kino.local` doesn't open:** switch to **IP address** in the QR code window. Some guest networks don't let devices talk to each other; use the phone's hotspot there.
- **Sound but no picture:** the browser doesn't support the video format. Open the film in a video app.
- **The SSD isn't recognised:** exFAT is the safest choice. Formatting a drive erases everything on it.
- **The Download folder can't be selected:** Android blocks the folder itself. A folder inside it works.

### Privacy and security

- **Read-only:** films can be watched, never changed or deleted.
- **Local only:** connections are accepted only from private networks (and VPNs), not from the open internet.
- **Password on by default:** repeated wrong attempts are slowed down, and QR codes expire after 10 minutes. You can sign out all devices at once.
- **Not encrypted:** Kino uses plain HTTP. On a Wi-Fi network you don't trust, others could listen in, so use your own hotspot there.

### Status

Kino is a young personal project. Automated tests cover the server, the background service and the app's screens, and the web page was
checked in Chromium. It has not been tested systematically on many phones, browsers and drives.

### Building

You need a JDK (17 or newer) and the Android SDK.

    ./gradlew :app:assembleDebug                                    # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew :server:test :app:testDebugUnitTest                   # run the tests
    ./gradlew :server:demo --args="/path/to/films 8080 password"    # try the server on a computer

To sign a release build with your own key, create `keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`,
then run `assembleRelease`. The key and this file are listed in `.gitignore` and don't belong in the repository.

| Folder | Contents |
|---|---|
| `app/` | Android app, Kotlin and Jetpack Compose |
| `server/` | streaming server and web page, without Android dependencies |
| `design/` | logo, generated by `build_icon.py` |

### License

Copyright © 2026 aetemsy. Kino is free software under the [GNU General Public License v3.0](LICENSE): you may use, study, share and change
it. If you publish a changed version, it has to be under the same licence, with its source code. There is no warranty.

Included from others, under their own licences: Google Sans Flex (font, SIL OFL 1.1) and Material Symbols (icons, Apache 2.0).

---

## Deutsch

**Schau die Filme von deinem Android-Handy, oder von einer angeschlossenen SSD, auf jedem anderen Gerät. Nichts wird kopiert, und das andere Gerät braucht nur einen Browser.**

[English](#kino) · **Deutsch**

Kino macht aus einem Android-Handy einen kleinen, privaten Streaming-Server für deine eigenen Filme. Einmal tippen, den QR-Code mit Tablet,
Handy oder Computer scannen und losschauen. Der Film bleibt, wo er ist, und wird über dein eigenes WLAN oder den Hotspot des Handys
übertragen. Ein Konto, eine Cloud oder eine Internetverbindung ist nicht nötig.

Entstanden ist Kino als einfachere Alternative zu einem FTP-Server auf dem Handy: ein übersichtlicher Bildschirm statt einer Seite voller
Server-Einstellungen, und ein Player, der für lange Filme, Pausen und wackliges WLAN gebaut ist.

![Die Kino-App: aus, bereit, bei der Wiedergabe und die Einstellungen](docs/app-de.png)

![Kino im Browser des anderen Geräts](docs/web-de.png)

### Funktionen

**Schauen**
- Läuft im Browser von Tablet, Handy oder Computer
- Vorschaubilder, Suche, Ordner und Folgen in natürlicher Reihenfolge (2 vor 10)
- *Weiterschauen* merkt sich die Stelle, und am Ende wird der nächste Film im Ordner angeboten
- Untertitel aus SRT-, VTT-, ASS- und SSA-Dateien, auch aus älteren Dateien mit kaputten Umlauten
- Nach einem WLAN-Aussetzer verbindet sich der Player selbst wieder und spielt an derselben Stelle weiter
- Filme, die der Browser nicht kann, gehen an eine Video-App wie VLC, ohne sie herunterzuladen

**Freigeben**
- Alle Videos auf dem Gerät, einzelne Ordner oder eine ganze SSD oder einen USB-Stick freigeben
- Ein Laufwerk lässt sich ab- und wieder anstecken, ohne es neu einzurichten
- Die Adresse bleibt gleich: `kino.local:8080`
- Kachel für die Schnelleinstellungen und automatisches Ausschalten nach 120 Minuten ohne Nutzung (einstellbar)
- WebDAV-Zugang für Video-Apps, die das unterstützen

**Design**
- Material 3 Expressive in den Farben deines Hintergrundbilds, in der App und im Browser
- Helles und dunkles Design, Deutsch und Englisch

### Einrichten

Du brauchst ein Handy mit Android 12 oder neuer.

1. Auf dem Handy **[Kino.apk](https://github.com/aetemsy/Kino/releases/latest/download/Kino.apk)** herunterladen und öffnen. Android fragt einmal, ob der Browser Apps installieren darf, und warnt eventuell vor einem unbekannten Entwickler.
2. Kino öffnen und auswählen, was du freigeben willst: **Videos auf diesem Gerät** einschalten oder **Ordner oder SSD hinzufügen** antippen.
3. Auf die große Form tippen. Kino ist jetzt an.
4. **QR-Code** antippen und mit dem anderen Gerät scannen. Du bist sofort angemeldet. Oder die Adresse aus der App öffnen und das Passwort eingeben.

Beide Geräte müssen im selben WLAN sein. Ohne WLAN schaltest du den Hotspot des Handys ein und verbindest das andere Gerät damit.

### Was spielt wo?

| Datei | Wiedergabe |
|---|---|
| MP4, M4V, MOV mit H.264 | direkt im Browser |
| HEVC, WebM, MKV | im Browser, wenn er das Format unterstützt |
| AVI, TS, WMV, FLV, MPG und andere | meist in einer Video-App |

Kino wandelt Filme nicht um, das abspielende Gerät muss das Format also unterstützen. Kann der Browser einen Film nicht abspielen, bietet Kino das Passende an:

| Gerät | Kino bietet an |
|---|---|
| iPhone, iPad | VLC oder Infuse |
| Android | jede installierte Video-App |
| Mac | eine Wiedergabeliste für VLC, oder Infuse |
| Windows, Linux | eine Wiedergabeliste für VLC |

Apps mit WebDAV können sich auch mit `http://kino.local:8080/dav` verbinden. Der Benutzername ist beliebig, das Passwort ist das aus Kino.

**Untertitel** werden erkannt, wenn sie neben dem Film liegen und genauso heißen, zum Beispiel `Film.srt` oder `Film.de.srt`. Gib dafür den
**Ordner** frei: Bei *Videos auf diesem Gerät* zeigt Android Apps keine Untertiteldateien.

### Wenn es hakt

- **Die Wiedergabe stoppt bei ausgeschaltetem Display:** Hintergrundnutzung erlauben, wenn Kino danach fragt.
- **Die Wiedergabe ruckelt:** **Kino-Modus** einschalten. Das Display bleibt an, aber schwarz, denn neuere Android-Versionen halten das WLAN sonst eventuell nicht auf voller Leistung.
- **`kino.local` öffnet sich nicht:** im QR-Fenster auf **IP-Adresse** umschalten. Manche Gast-WLANs verbieten Geräten, miteinander zu sprechen; dort den Hotspot des Handys nehmen.
- **Ton, aber kein Bild:** Der Browser unterstützt das Videoformat nicht. Öffne den Film in einer Video-App.
- **Die SSD wird nicht erkannt:** exFAT ist die sicherste Wahl. Beim Formatieren wird alles auf dem Laufwerk gelöscht.
- **Der Ordner „Download“ lässt sich nicht auswählen:** Android sperrt den Ordner selbst. Ein Unterordner darin funktioniert.

### Datenschutz und Sicherheit

- **Nur Lesezugriff:** Filme lassen sich ansehen, aber nie ändern oder löschen.
- **Nur lokal:** Verbindungen werden nur aus privaten Netzen (und VPNs) angenommen, nicht aus dem offenen Internet.
- **Passwort ab Werk an:** Wiederholte Fehlversuche werden gebremst, und QR-Codes laufen nach 10 Minuten ab. Du kannst alle Geräte auf einmal abmelden.
- **Nicht verschlüsselt:** Kino nutzt einfaches HTTP. In einem WLAN, dem du nicht vertraust, könnten andere mitlesen. Nimm dort deinen eigenen Hotspot.

### Stand

Kino ist ein junges, persönliches Projekt. Automatische Tests prüfen den Server, den Hintergrunddienst und die Ansichten der App, und die
Weboberfläche wurde in Chromium geprüft. Auf vielen verschiedenen Handys, Browsern und Laufwerken ist Kino nicht systematisch getestet.

### Bauen

Du brauchst ein JDK (17 oder neuer) und das Android SDK.

    ./gradlew :app:assembleDebug                                    # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew :server:test :app:testDebugUnitTest                   # Tests ausführen
    ./gradlew :server:demo --args="/pfad/zu/filmen 8080 passwort"   # Server am Computer ausprobieren

Für einen Release mit eigener Signatur legst du eine `keystore.properties` mit `storeFile`, `storePassword`, `keyAlias` und `keyPassword` an
und startest `assembleRelease`. Schlüssel und Datei stehen in `.gitignore` und gehören nicht ins Repository.

| Ordner | Inhalt |
|---|---|
| `app/` | Android-App, Kotlin und Jetpack Compose |
| `server/` | Streaming-Server und Weboberfläche, ohne Android-Abhängigkeiten |
| `design/` | Logo, erzeugt mit `build_icon.py` |

### Lizenz

Copyright © 2026 aetemsy. Kino ist freie Software unter der [GNU General Public License v3.0](LICENSE): Du darfst sie nutzen, untersuchen,
weitergeben und ändern. Wer eine geänderte Version veröffentlicht, muss das unter derselben Lizenz und mit Quellcode tun. Eine Garantie gibt es nicht.

Von anderen enthalten, unter deren eigenen Lizenzen: Google Sans Flex (Schrift, SIL OFL 1.1) und Material Symbols (Symbole, Apache 2.0).
