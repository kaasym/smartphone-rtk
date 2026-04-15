# smartphone-rtk — NTRIP-/RTK-Korrekturen im internen Smartphone-GNSS-Chip

> **Hinweis:** Dieses Projekt versucht, RTCM3-Korrekturdaten direkt in
> den internen GNSS-Empfänger eines handelsüblichen Android-Smartphones
> einzuspeisen, um eine RTK-gestützte Mock-Location zu erzeugen.
> Parallel dazu enthält das Repository eine komplette
> NTRIP-Basisstations-Infrastruktur (Notebook oder Raspberry Pi Zero 2 W)
> mit einem Multi-GNSS-Empfänger als Referenzstation.
>
> **Kurz auf Englisch:** An Android app that injects RTCM3 correction
> data into the internal smartphone GNSS chip (Mock-Location approach)
> plus a full NTRIP base-station stack running on a Debian notebook or
> Raspberry Pi Zero 2 W. GPL-3 licensed, experimental research project.

---

## 1. Motivation

Für externe GNSS-Empfänger (Bluetooth-Receiver, USB-GNSS-Sticks) gibt es
seit Jahren Android-Apps, die RTCM-Korrekturen einspeisen und über
einen Mock-Location-Provider dem restlichen System bereitstellen. Für
den **internen GNSS-Chip** eines Smartphones existiert diese Möglichkeit
in öffentlich verfügbaren Apps kaum bis gar nicht, obwohl moderne
Android-Geräte ab Android 7 Raw-GNSS-Messungen (Pseudoranges und
Carrier-Phase) über die öffentliche API ausliefern.

Ziel dieses Projekts ist, genau diese Lücke zu schließen: RTCM3-Daten
einer eigenen oder öffentlichen Basisstation werden über NTRIP bezogen,
mit den Raw-Messungen des Smartphones in RTKLIB kombiniert und das
Ergebnis als Mock-Location-Provider bereitgestellt.

## 2. Scope / Phasen

1. **MVP:** NTRIP-Client, Foreground-Service, Mock-Location-Passthrough.
2. **Raw Measurements:** Lesen der `GnssMeasurement`-Callbacks, Aufbereitung.
3. **RTK-Engine:** RTKLIB via NDK/JNI, Fix-and-Hold-AR, Carrier-Phase-Handling.
4. **Export:** RINEX-Observation-Logs für spätere Post-Processing-Analysen.

Stand zum Zeitpunkt der Veröffentlichung: Phasen 1–3 sind als Prototyp
implementiert, Fix-Raten und Genauigkeit hängen stark von Chipsatz und
Empfangsumgebung ab (siehe Abschnitt „Haftungsausschluss").

## 3. Architektur

```
┌──────────────────────────────┐        ┌──────────────────────────────┐
│ Android-App (Rover)          │        │ Basisstation (Notebook / Pi) │
│                              │        │                              │
│  GnssMeasurement-Callback    │        │  GNSS-Empfänger (USB-Serial) │
│         │                    │        │         │                    │
│         ▼                    │        │         ▼                    │
│  RTKLIB (NDK/JNI)            │        │  gnss-proxy (Python)         │
│   ├── Phase Handling         │        │   └── Binary → TCP 2110      │
│   ├── Fix-and-Hold AR        │        │         │                    │
│   └── Mock-Location          │        │         ▼                    │
│         │                    │  TCP   │  gnss-caster (str2str)       │
│         ▼                    │ 2102   │   └── RTCM3 MSM4 → TCP 2103  │
│  Android-System              │◀───────│         │                    │
│                              │  RTCM3 │         ▼                    │
└──────────────────────────────┘        │  gnss-merger (Python)        │
                                        │   ▲                          │
                                        │   │ TCP 2104 (BKG-Ephem)     │
                                        │   │                          │
                                        │  gnss-bkg-ephem (str2str)    │
                                        │   └── NTRIP-Client → BKG     │
                                        └──────────────────────────────┘
                                                      ▲
                                                      │ RTCM 1019/1020/
                                                      │        1042/1046
                                              products.igs-ip.net
                                              (BKG Broadcast-Ephemeriden)
```

Der externe Port `2102` ist der einzige nach außen sichtbare Port der
Basisstation. Alle internen Ports (`2103`, `2104`, `2110`) sollten auf
`127.0.0.1` gebunden bleiben.

## 4. Hardware

Das Projekt wurde mit der folgenden Hardware entwickelt und getestet.
Andere Kombinationen sind grundsätzlich möglich, erfordern aber ggf.
Anpassungen (siehe Haftungsausschluss).

### Rover (Smartphone)

- **Xiaomi 14T Pro** mit MediaTek Dimensity 9300+.
- Liefert Raw-GNSS-Messungen (L1 + partiell L5), Carrier-Phase
  (`ADR_STATE_VALID`) mit hoher, aber intermittierender Verfügbarkeit
  (74–86 % outdoor). Kein Luftdrucksensor (Barometer).

### Basis-Empfänger

- **ByNav C2-M2X** (Firmware V7.97 oder neuer), konfiguriert als `BASE`
  mit Multi-GNSS-Tracking (GPS L1/L1C/L2C/L5, GLONASS G1/G2, Galileo
  E1/E5a/E5b/E6, BeiDou-2/3, QZSS, NavIC).
- Ausgabe: NovAtel-Binary auf COM1, wird per Python-Proxy an `str2str`
  weitergereicht und dort nach RTCM3 MSM4 (1074/1084/1094/1124 + 1006 +
  1019/1020/1042/1046) konvertiert.

### Antenne

- **ArduSimple Calibrated Survey GNSS Quadband** (IP67).
  NGS-kalibriert (im NRCan-ANTEX-Satz `igs20_nrcan.atx` als
  `AS-ANT3BCAL01` enthalten), L1/L2/L5/L6, aktive LNA (Speisung über
  Koax vom Empfänger).

### Server

- **Debian-Notebook** (initial) oder
- **Raspberry Pi Zero 2 W** (Migrationsziel, kompakt, ~2 W, alle
  Services 1:1 lauffähig — siehe `RaspberryPiZero2W/`).

Eine eingehende USB-Speisung reicht auf dem Pi Zero 2 W **nicht** für
den ByNav-Empfänger aus — ein aktiver USB-Hub mit eigenem Netzteil ist
Pflicht.

## 5. Software-Stack

### Android-App (`GnssRtkApp/`)

- **Kotlin** mit **Jetpack Compose** als UI.
- **Hilt** für Dependency Injection, **Room** für lokale Konfiguration,
  **Coroutines** für Nebenläufigkeit.
- **NTRIP-Client** auf Basis eines rohen TCP-Sockets (persistenter
  Binärstrom, bidirektional mit GGA-Uplink — OkHttp wird nur für den
  Sourcetable-Abruf verwendet).
- **Foreground-Service** `GnssService` hält sowohl den NTRIP-Stream als
  auch die `GnssMeasurement`-Registrierung am Leben.
- **RTK-Engine:** Eigenes NDK-Modul (`rtklib/`), bindet RTKLIB per JNI
  ein. Konfiguration: Fix-and-Hold-AR für GPS/Galileo, konservative
  GLONASS-AR-Abschaltung wegen FDMA-Inter-Frequency-Bias, BeiDou-AR
  konservativ aus.
- **Mock-Location-Provider:** Gibt das RTK-Ergebnis an das
  Android-System weiter, sobald vom Benutzer „Mock Location App"
  aktiviert ist.

### Serverseitige Services (`server/`, `RaspberryPiZero2W/services/`)

- **`bynav_proxy.py`** — liest den NovAtel-Binary-Stream, patcht
  `GPSEPHEMB` (ID 7) auf `RAWEPHEM` (ID 41) damit `str2str` die
  Nachrichten akzeptiert, und stellt den Strom auf TCP 2110 bereit.
- **`gnss-caster.service`** — `str2str` konvertiert den
  NovAtel-Strom nach RTCM3 MSM4 (Port 2103).
- **`gnss-bkg-ephem.service`** — `str2str` holt Broadcast-Ephemeriden
  (1019/1020/1042/1046) vom BKG-Caster (Port 2104).
- **`gnss-bkg-feed.service`** — speist die BKG-Ephemeriden zusätzlich
  auf einen zweiten UART des ByNav-Empfängers, damit dieser schneller
  konvergiert.
- **`rtcm_merger.py`** — mischt die beiden Ströme (2103 + 2104) und
  stellt den finalen RTCM3-Strom auf Port 2102 bereit (`0.0.0.0`,
  damit Rover-Clients im LAN zugreifen können).
- **`gnss-c2m2x-init.service`** — One-Shot beim Boot, konfiguriert den
  Empfänger per `c2m2x_base_config.sh` als BASE mit MSM4-Ausgabe.
- **`gnss-health-check.service`** — periodische Gesundheitsprüfung.

## 6. Setup

### Basisstation

- **Notebook-Variante:** `server/RESTORE.md`.
- **Raspberry Pi Zero 2 W:** `RaspberryPiZero2W/SETUP.md` mit
  Abhak-`CHECKLISTE.md` und `EINKAUFSLISTE.md`.

Beide Varianten nutzen dieselben Service-Definitionen aus
`RaspberryPiZero2W/services/`. Vor dem ersten Start müssen
Basis-Position (über 24 h PPP) und die BKG-NTRIP-Zugangsdaten eingetragen
werden; beides ist im jeweiligen Setup-Dokument beschrieben.

### Android-App

- Android Studio öffnen, Ordner `GnssRtkApp/`.
- `local.properties` mit `sdk.dir=…` anlegen (nicht eingecheckt).
- **Base-Position** in `GnssRtkApp/rtklib/src/main/cpp/rtklib_jni.c` auf
  die eigenen ECEF-Koordinaten setzen (als Fallback bis das erste
  RTCM-1006 vom Caster eintrifft).
- **Default-Host** in `GnssRtkApp/app/src/main/java/com/gnssrtk/app/domain/model/NtripConfig.kt`
  auf die IP der eigenen Basisstation setzen.
- Build-Variante `debug` auf dem Gerät installieren, in den
  Entwickleroptionen „Mock Location App" auf die App setzen,
  Standortzugriff + Hintergrundrechte erteilen.

Das Repository enthält **bewusst keine vorkompilierten APK-Dateien**.
Jeder Nutzer baut sich seine eigene Binärdatei aus dem Quellcode.

## 7. Debugging-Methodik

Ein Projekt mit so vielen beweglichen Teilen (Hardware-Empfänger,
Binary-Protokoll-Umsetzungen, RTCM-Stream, JNI-Bridge, Carrier-Phase)
lässt sich ohne strukturiertes Debugging nicht beherrschen. Die
wichtigsten Werkzeuge und Vorgehensweisen:

- **RTCM-Stream direkt inspizieren.** Mit `nc`, `socat` und einer kurzen
  Python-Funktion zum MSM4-Decoding lässt sich jede Nachricht auf dem
  Port 2102 lesen und auf `lock_time`, `half_cycle`-Flags, GNSS-System,
  Signal-IDs prüfen. So wurde im Projektverlauf z. B. entdeckt, dass
  der Empfänger auf vielen Signalen ein dauerhaft gesetztes
  Half-Cycle-Ambiguity-Flag liefert — woraufhin die Rover-Seite
  entsprechend angepasst wurde (LLI-Handling in `rtklib_jni.c`).
- **`ADR_STATE`-Monitoring auf dem Smartphone.** Die Carrier-Phase
  kann pro Epoche von `VALID` auf `0` und zurück springen. Ein Log mit
  Satellit, Signal und Bit-Maske macht diese Schwankungen sichtbar und
  erlaubt, den LLI-Slip-Flag in der Rover-Obs-Struktur korrekt zu setzen.
- **Lokale PPP-Verarbeitung.** `run_ppp.sh` lädt CODE-Precise-Products
  (MGEX bevorzugt) und verarbeitet RINEX-Observationen via RTKLIB
  `rnx2rtkp`. Damit lassen sich Basis-Koordinaten unabhängig von
  externen Diensten validieren.
- **Externe PPP-Validierung.** 30-Sekunden-RINEX für CSRS-PPP
  hochladen; ein abweichendes Ergebnis war ein wertvoller Hinweis auf
  einen falsch formatierten RINEX-Header (Antennenname muss in Spalten
  21–40, nicht 1–20 — zu finden in der `convbin`-Option `-ha`).
- **ByNav-Diagnose per Monitor-Port.** Der COM2-Port des Empfängers
  liefert `BESTPOSA` und `GPGGA` im Klartext, ideal um in einer
  zweiten SSH-Shell live mitzulesen, während Konfigurationsänderungen
  über COM1 ausprobiert werden. **Wichtig:** `FRESET` niemals
  ausprobieren — der Befehl führt einen Factory-Reset ohne Rückfrage
  aus und löscht die komplette Konfiguration.
- **Service-Logs via `journalctl -u gnss-caster -f`.** Der Bytes-per-
  Second-Wert von `str2str` ist ein schneller Sanity-Check, ob
  RTCM tatsächlich erzeugt wird.
- **Systematischer Gesundheitscheck.** `server/gnss_status.sh` prüft in
  acht Stufen Hardware, Konfiguration, Satellitenempfang,
  RTCM-Ausgabe, Caster, Netzwerk, Smartphone-Erreichbarkeit und
  externe Dienste — inklusive konkreter Fix-Hinweise bei Fehlern.

## 8. Lizenz

Das Projekt steht unter der **GNU General Public License v3.0** (siehe
`LICENSE`). Eingebetteter RTKLIB-Code bleibt unter der BSD 2-Clause
License von T. Takasu, siehe `THIRD_PARTY_LICENSES.md`.

## 9. Danksagungen

### Claude Code (Anthropic)

Der gesamte Android-App-Code (Kotlin, Jetpack Compose, Hilt, Room,
NTRIP-Client, Foreground-Service), die NDK-Bindings nach RTKLIB,
die serverseitigen Python-Services (`bynav_proxy.py`,
`rtcm_merger.py`), die systemd-Units für Notebook und Raspberry Pi,
die PPP-Automatisierung (`run_ppp.sh`), die Debugging-Strategien
(Half-Cycle-Handling, ADR-State-Monitoring, RINEX-Header-Korrektur),
die gesamte Setup-Dokumentation sowie diese README wurden in enger
Zusammenarbeit mit **Claude Code** (Anthropic) entwickelt — von der
Architekturentscheidung über RTCM-Stream-Analyse bis zur
Hardware-Integration.

Ohne dieses Werkzeug wäre ein Einzelprojekt mit dieser Tiefe —
Android-App, NDK-Bridge, Server-Stack, PPP-Pipeline, Binary-
Protokoll-Patches, RTK-Tuning — in vertretbarer Zeit kaum möglich
gewesen. Ein großer Dank dafür.

### Weitere

- **RTKLIB** von T. Takasu und der `rtklibexplorer`-Fork (Branch
  `demo5`) — das Rückgrat der gesamten RTK-Verarbeitung.
- **ByNav** für den C2-M2X-Empfänger und die ausführliche
  Protokolldokumentation (UG017, AN085).
- **Termux** für die vollwertige Linux-Shell auf Android — ohne sie
  wäre das Deployment, Debugging und Log-Sammeln direkt auf dem
  Rover-Smartphone in dieser Form nicht möglich gewesen.
- **BKG (Bundesamt für Kartographie und Geodäsie)** für den
  NTRIP-Zugang zu den Broadcast-Ephemeriden-Streams.
- **NRCan / CSRS-PPP** für den frei verfügbaren PPP-Service zur
  Basis-Positionsbestimmung.
- **ArduSimple** für die NGS-kalibrierte Multi-Band-Antenne.
- **IGS / NGS** für die frei verfügbaren ANTEX-
  Antennenkalibrierungen.
- **CODE (AIUB Bern)** für die frei bereitgestellten Precise-
  Ephemeris- und Clock-Produkte (MGEX).

## 10. Haftungsausschluss / Eigenverantwortung

Die Nutzung dieses Projekts erfolgt **auf eigene Verantwortung**. Es
werden **keine Gewährleistungen** jeglicher Art übernommen — weder für
Korrektheit, Verfügbarkeit, Sicherheit noch für Eignung für einen
bestimmten Zweck. Es gilt die „AS IS"-Klausel der GPL-3 (siehe
`LICENSE`, Sektionen 15 und 16).

**Kein Einsatz in sicherheitskritischen Anwendungen.** Das Projekt ist
ausdrücklich **nicht** für Navigation im Straßen-, Bahn-, Luft- oder
Schiffsverkehr, für rechtlich bindende Vermessungen, für medizinische
Geräte oder andere sicherheitskritische Systeme gedacht oder geeignet.

### Hardware-spezifische Einschränkungen

Die tatsächliche Nutzbarkeit hängt stark von der eingesetzten Hardware
ab. Folgende Unterschiede können die Nutzung erheblich einschränken
oder unmöglich machen:

- Nicht jedes Smartphone liefert **Raw-GNSS-Messungen** — erst ab
  Android 7 und je nach Chipsatz/Hersteller verfügbar.
- Die Verfügbarkeit der **Carrier-Phase** (`ADR_STATE_VALID`) schwankt
  stark zwischen Chipsatz-Familien (Qualcomm Snapdragon, MediaTek
  Dimensity, Samsung Exynos, Google Tensor). Für stabilen RTK-Fix
  ist eine hohe, konstante ADR-Verfügbarkeit nötig.
- **Dual-Frequency-Empfang (L1+L5)** ist nur auf ausgewählten
  Smartphone-Modellen vorhanden.
- Das Verhalten des **Mock-Location-Providers** unterscheidet sich
  zwischen Android-Versionen und OEM-Skins (MIUI / HyperOS, OneUI,
  ColorOS, …). Teils sind zusätzliche Entwickleroptionen oder
  Berechtigungen notwendig.
- Basisstations-Empfänger anderer Hersteller benötigen andere
  Binary-Protokolle — `bynav_proxy.py` ist spezifisch für den
  ByNav C2-M2X (NovAtel-kompatibles Binary, GPSEPHEMB-Patch).
- **RF-Umgebung, Antennenmontage, freier Himmelsblick** sowie
  Multipath haben massiven Einfluss auf die Fix-Verfügbarkeit — eine
  perfekte Software hilft nicht über eine suboptimale Antennen-
  position hinweg.

### Projekt-Charakter

Das Projekt ist ein **experimentelles Forschungs- und Lernprojekt**
eines einzelnen Entwicklers, kein Produkt mit Support-Garantie oder
SLA. Issues und Pull-Requests sind willkommen, werden aber
best-effort und in freier Zeit bearbeitet.

---

## 11. Kontakt

- **Issues und Pull-Requests:** via GitHub.
- **Lizenzfragen:** siehe `LICENSE` und `THIRD_PARTY_LICENSES.md`.
