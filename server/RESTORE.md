# GNSS Basisstation — Komplette Restore-Anleitung (Debian-Notebook)

Dieses Dokument beschreibt den Wiederaufbau der Server-Seite auf einem
Debian-Notebook. Für einen frischen Aufbau auf einem Raspberry Pi Zero 2 W
existiert eine eigene Anleitung unter `RaspberryPiZero2W/SETUP.md`.

## Hardware (Beispiel)

- **Host:** Debian-Notebook mit WLAN
- **GNSS-Empfänger:** ByNav C2-M2X (Firmware V7.97 oder neuer), USB-Serial
  (CH34x Dual)
- **Antenne:** NGS-kalibrierte Multi-Band-Antenne mit aktiver LNA,
  Stromversorgung über Koax vom Empfänger
- **USB-Ports des C2-M2X:**
  - COM1 → `/dev/c2m2x` (Daten, NovAtel Binary Output)
  - COM2 → `/dev/c2m2x_port2` (Monitoring, BESTPOSA/GPGGA)
  - COM3 → `/dev/ttyACM3` (optionales PPP-Logging)

## Basis-Position

Die exakte Basis-Position muss vor dem Produktivbetrieb ermittelt werden
(siehe `run_ppp.sh` für eine lokale PPP-Verarbeitung oder einen der freien
externen PPP-Dienste). Beispielhafte Darstellung:

```
Geodätisch: <LAT>, <LON>, <HEIGHT>m (ellipsoidisch, WGS84)
ECEF:       <X>, <Y>, <Z>  (Meter, WGS84)
```

Die Genauigkeit der Basis-Position geht 1:1 in die Rover-Position ein —
eine 24-stündige statische Aufzeichnung wird empfohlen.

## Architektur (4 systemd-Services)

```
ByNav COM1 (NovAtel Binary)
    |
    v
gnss-proxy (bynav_proxy.py, Port 2110)
    |  patcht GPSEPHEMB ID 7 -> 41 für RTKLIB-Kompatibilität
    v
gnss-caster (str2str, Port 2103)
    |  konvertiert RANGECMPB -> RTCM3 MSM4
    |  (1074, 1084, 1094, 1124, 1006, 1019, 1020, 1042, 1046)
    v
gnss-merger (rtcm_merger.py, Port 2102) <-- gnss-bkg-ephem (str2str, Port 2104)
    |                                        (BKG BCEP00BKG0 Broadcast-Ephemeriden)
    v
Port 2102 (0.0.0.0) --> App / Rover
```

**Wichtig:** Port 2102 muss auf `0.0.0.0` lauschen, damit Rover-Clients im
lokalen Netz zugreifen können. Alle internen Ports (2103, 2104, 2110)
sollten auf `127.0.0.1` gebunden bleiben.

---

## Schritt 1: Pakete installieren

```bash
sudo apt update
sudo apt install -y python3 socat curl git build-essential
```

RTKLIB-Binaries (`str2str`, `convbin`) manuell aus dem Quellcode bauen.
Siehe `rtklib-source/` bzw. den rtklibexplorer-Fork:

```bash
cd rtklib-source/app/consapp/str2str/gcc && make
sudo cp str2str /usr/local/bin/
cd ../../convbin/gcc && make
sudo cp convbin /usr/local/bin/
```

## Schritt 2: udev-Regeln

Seriennummer des eigenen ByNav-Empfängers mit
`udevadm info -a -n /dev/ttyACM0 | grep '{serial}'` ermitteln und einsetzen:

```bash
sudo tee /etc/udev/rules.d/99-gnss.rules << 'EOF'
# ByNav C2-M2X USB-Serial (QinHeng CH34x Dual Serial)
# <DEINE_SERIENNUMMER> via `udevadm info -a -n /dev/ttyACM0` ermitteln
SUBSYSTEM=="tty", ATTRS{idVendor}=="1a86", ATTRS{idProduct}=="55d2", ATTRS{serial}=="<DEINE_SERIENNUMMER>", ENV{ID_USB_INTERFACE_NUM}=="00", SYMLINK+="c2m2x", MODE="0666"
SUBSYSTEM=="tty", ATTRS{idVendor}=="1a86", ATTRS{idProduct}=="55d2", ATTRS{serial}=="<DEINE_SERIENNUMMER>", ENV{ID_USB_INTERFACE_NUM}=="02", SYMLINK+="c2m2x_port2", MODE="0666"
# u-blox GNSS Receiver (optional)
SUBSYSTEM=="tty", ATTRS{idVendor}=="1546", ATTRS{idProduct}=="01a8", SYMLINK+="ublox", MODE="0666"
# Fallback ohne Seriennummer — nur sinnvoll wenn nur EIN CH34x-Gerät angeschlossen ist
SUBSYSTEM=="tty", ENV{ID_VENDOR_ID}=="1a86", ENV{ID_MODEL_ID}=="55d2", ENV{ID_USB_INTERFACE_NUM}=="00", SYMLINK+="c2m2x", MODE="0666"
SUBSYSTEM=="tty", ENV{ID_VENDOR_ID}=="1a86", ENV{ID_MODEL_ID}=="55d2", ENV{ID_USB_INTERFACE_NUM}=="02", SYMLINK+="c2m2x_port2", MODE="0666"
EOF
sudo udevadm control --reload-rules
sudo udevadm trigger
```

## Schritt 3: Scripts installieren

```bash
sudo cp bynav_proxy.py rtcm_merger.py /usr/local/bin/
sudo cp c2m2x_base_config.sh gnss-health-check.sh gnss-restart-all.sh \
        gnss_status.sh c2m2x_log_raw.sh c2m2x_status.sh /usr/local/bin/
sudo chmod +x /usr/local/bin/bynav_proxy.py /usr/local/bin/rtcm_merger.py \
              /usr/local/bin/*.sh
```

## Schritt 4: BKG-Zugangsdaten

```bash
sudo tee /etc/gnss-bkg-credentials.env << 'EOF'
BKG_NTRIP_URL=ntrip://<BKG_USER>:<BKG_PASSWORD>@products.igs-ip.net:2101/BCEP00BKG0
EOF
sudo chmod 600 /etc/gnss-bkg-credentials.env
```

> **Hinweis:** Eigenen BKG-NTRIP-Zugang beim BKG beantragen. Niemals
> Klartext-Credentials in Versionskontrolle einchecken.

## Schritt 5: systemd-Services

Die Service-Definitionen sind unter `../RaspberryPiZero2W/services/` zu
finden (identisch für Notebook und Pi). Die relevanten Einheiten:

- `gnss-proxy.service` — ByNav Binary Proxy (patcht GPSEPHEMB ID 7 → 41)
- `gnss-caster.service` — str2str RANGECMPB → RTCM3 (Port 2103)
- `gnss-bkg-ephem.service` — BKG Broadcast-Ephemeriden (Port 2104)
- `gnss-bkg-feed.service` — BKG-Ephemeriden direkt an den Empfänger
- `gnss-merger.service` — RTCM-Stream-Merger → Port 2102 (extern)
- `gnss-c2m2x-init.service` — One-Shot ByNav-Initialisierung beim Boot
- `gnss-health-check.service` — Timer-basierter Health-Check

```bash
sudo cp ../RaspberryPiZero2W/services/*.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable gnss-proxy gnss-caster gnss-bkg-ephem \
                       gnss-bkg-feed gnss-merger gnss-c2m2x-init
sudo systemctl start gnss-proxy
sleep 1
sudo systemctl start gnss-caster gnss-bkg-ephem
sleep 1
sudo systemctl start gnss-merger
```

**Wichtig:** Vor dem Start die ECEF-Koordinaten in
`gnss-caster.service` und `c2m2x_base_config.sh` durch die eigenen
PPP-Ergebnisse ersetzen.

## Schritt 6: Crontab (optional)

```bash
sudo crontab -e
# Eintragen:
# */5 * * * * /usr/local/bin/gnss-health-check.sh
```

## Schritt 7: ByNav C2-M2X initialisieren

```bash
# Automatisch via gnss-c2m2x-init.service beim Boot, oder manuell:
c2m2x_base_config.sh -x <BASE_ECEF_X> -y <BASE_ECEF_Y> -z <BASE_ECEF_Z>
```

**Warnung:** Niemals `FRESET` auf dem ByNav-Empfänger ausführen — der
Befehl führt einen Factory-Reset ohne Rückfrage aus und löscht die
gesamte Konfiguration.

## Schritt 8: Verifizierung

```bash
# Service-Status
systemctl status gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem

# Datenfluss prüfen (> 0 bytes pro Sekunde erwartet)
timeout 5 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | wc -c

# RTCM-Nachrichten prüfen
timeout 5 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | xxd | head

# ByNav-Status (BESTPOSA + GPGGA erwartet)
cat /dev/c2m2x_port2

# Health-Check manuell
gnss-health-check.sh
```

## Wichtige Hinweise

- **Port 2102** muss auf `0.0.0.0` lauschen (nicht `127.0.0.1`), damit
  Rover-Clients im lokalen Netz zugreifen können.
- **Basis-Koordinaten** müssen an mehreren Stellen konsistent sein:
  1. ByNav-Empfänger: `FIX POSITION` (über `c2m2x_base_config.sh`)
  2. `str2str`: `-p lat lon hgt` (in `gnss-caster.service`)
  3. Rover-App: `rtklib_jni.c` `prcopt.rb[]` (ECEF)
- **Service-Reihenfolge:** `proxy` → `caster` + `bkg-ephem` → `merger`
- ByNav-Referenzdokumentation: UG017 (Interface Protocol),
  AN085 (Base/Rover Setup)
