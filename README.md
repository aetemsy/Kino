# Kino

Filme vom Android-Handy, oder von einer angeschlossenen SSD, auf jedem anderen Gerät schauen. Ohne sie zu übertragen.
*Watch films from your Android phone, or an SSD plugged into it, on any other device without copying them. [English below](#english).*

![Kino auf dem Handy](docs/app.png)

![Kino im Browser](docs/web.png)

- Läuft im Browser: Tablet, Handy oder Computer, ohne dort etwas zu installieren
- Feste Adresse `kino.local:8080` und Anmeldung per QR-Code
- Vorschaubilder, Suche, „Weiterschauen“, Untertitel
- Verbindet sich nach einem WLAN-Aussetzer selbst wieder und spielt an derselben Stelle weiter
- Passwortschutz ab Werk, nur Lesezugriff, nur im eigenen Netz
- Material 3 Expressive, Deutsch und Englisch, Android 12 oder neuer (Sprachwahl in der App ab Android 13)

## Einrichten

1. Kino öffnen und Filme freigeben: Schalter „Videos auf diesem Gerät“ oder „Ordner oder SSD hinzufügen“.
2. Auf die große Form tippen. Kino ist jetzt an.
3. „QR-Code“ antippen und mit dem anderen Gerät scannen, oder die angezeigte Adresse im Browser öffnen.

## Was spielt wo?

| Datei | Wiedergabe |
|---|---|
| MP4, M4V, MOV mit H.264 | direkt im Browser |
| HEVC, WebM, MKV | im Browser, wenn er das Format kann |
| alles andere | über eine Video-App |

Kann der Browser einen Film nicht abspielen, bietet Kino eine Video-App an: VLC oder Infuse auf iPhone und iPad, eine installierte
Video-App auf Android, eine Wiedergabeliste für VLC am Computer. Apps mit WebDAV können Kino unter `http://kino.local:8080/dav` einbinden.

Untertitel (`Film.srt`, `Film.de.srt`) werden erkannt, wenn sie neben dem Film liegen und der **Ordner** freigegeben ist.
Bei „Videos auf diesem Gerät“ zeigt Android Apps keine Untertiteldateien.

## Wenn es hakt

- **Hintergrundnutzung erlauben**, wenn Kino danach fragt.
- **Kino-Modus** antippen: Das Display bleibt an, aber schwarz. Neuere Android-Versionen halten das WLAN sonst eventuell nicht auf voller Leistung.
- **`kino.local` öffnet sich nicht:** im QR-Fenster auf „IP-Adresse“ umschalten. Manche Gast-WLANs verbieten Geräten, miteinander zu sprechen; dann den eigenen Hotspot nehmen.
- **SSD wird nicht erkannt:** Am zuverlässigsten ist exFAT. (Formatieren löscht alles.)
- Der Ordner „Download“ selbst lässt sich in Android nicht freigeben, ein Unterordner darin schon.

## Sicherheit

Kino kann Filme nur lesen, nie ändern oder löschen, und bremst wiederholte falsche Passwörter. Die Übertragung ist **nicht verschlüsselt**
(HTTP): In einem fremden WLAN könnten andere mitlesen, dort besser den eigenen Hotspot nutzen.

## Bauen

    ./gradlew :server:test :app:testDebugUnitTest                   # Tests
    ./gradlew :app:assembleDebug                                    # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew :server:demo --args="/pfad/zu/filmen 8080 passwort"   # Server am Computer ausprobieren

Für `assembleRelease` mit eigener Signatur eine `keystore.properties` mit `storeFile`, `storePassword`, `keyAlias` und `keyPassword` anlegen.
Schlüssel und Datei stehen in `.gitignore` und gehören nicht ins Repository.

- `server/` Streaming-Server und Weboberfläche, ohne Android-Abhängigkeiten
- `app/` Android-App (Jetpack Compose)
- `design/` Logo, erzeugt aus `build_icon.py`

## English

Share videos or a folder, tap the big shape, then scan the QR code with the other device or open the address in its browser. MP4 and MOV
usually play in the browser; for anything it can't play, Kino hands over to a video app such as VLC. If playback stalls, allow background use
and turn on cinema mode. Traffic is not encrypted, so prefer your own hotspot on Wi-Fi networks you don't trust.

Schrift / font: Google Sans Flex (SIL OFL 1.1). Symbole / icons: Material Symbols (Apache 2.0).
