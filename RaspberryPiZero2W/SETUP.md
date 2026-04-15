# Raspberry Pi Zero 2 W — Komplette Einrichtungsanleitung

Stand: 2026-04-09
Entspricht inhaltlich `server/RESTORE.md` (Notebook-Variante), angepasst für den Raspberry Pi Zero 2 W.

---

## Uebersicht

```
Powered USB Hub (5V/3A Netzteil)
    |--- ByNav C2-M2X (ttyACM0 Daten, ttyACM3 Kommando)
    |--- [optional] MIKROE Click Logger / u-blox MAX-F10S (ttyUSB0-3)
    |
    USB-OTG-Adapter
    |
Raspberry Pi Zero 2 W (Micro-USB Data Port)
    |
    Micro-USB Power Port (5V/2.5A Netzteil)
    |
    WiFi 2.4 GHz → FritzBox → Internet + LAN
    |
    Port 2102 (0.0.0.0) → Android App
```

---

## Phase 1: SD-Karte vorbereiten (am Windows-PC)

### 1.1 Raspberry Pi OS Lite flashen

1. **Raspberry Pi Imager** herunterladen: https://www.raspberrypi.com/software/
2. OS waehlen: **Raspberry Pi OS Lite (64-bit)** (kein Desktop noetig)
3. SD-Karte einlegen und flashen
4. **VOR dem Flashen** im Imager die Einstellungen oeffnen (Zahnrad):
   - Hostname: `gnss-base`
   - SSH aktivieren: Ja (Passwort-Authentifizierung)
   - Username: `user` (gleich wie auf Notebook fuer Kompatibilitaet)
   - Passwort: [sicheres Passwort setzen]
   - WLAN konfigurieren:
     - SSID: [deine FritzBox SSID]
     - Passwort: [dein WLAN-Passwort]
     - Land: DE
   - Locale: Europe/Berlin, de

### 1.2 Erster Boot

1. SD-Karte in Pi einlegen
2. USB Hub + ByNav anschliessen (noch NICHT am Pi Data-Port)
3. Nur Power-Kabel anschliessen → Pi bootet
4. ~60-90 Sekunden warten
5. In FritzBox nachschauen welche IP der Pi bekommen hat
   - Oder: `ping gnss-base.local` (mDNS)
6. SSH verbinden: `ssh user@gnss-base.local`

---

## Phase 2: Grundsystem einrichten

### 2.1 System aktualisieren

```bash
sudo apt update && sudo apt upgrade -y
```

### 2.2 Benoetigte Pakete installieren

```bash
sudo apt install -y \
    build-essential \
    git \
    python3 \
    socat \
    curl \
    bc \
    jq \
    vim \
    tmux \
    usbutils \
    rsync
```

### 2.3 RTKLIB kompilieren (str2str + convbin)

```bash
cd /home/user
git clone -b demo5 https://github.com/rtklibexplorer/RTKLIB.git
cd RTKLIB/app/consapp/str2str/gcc
make
sudo cp str2str /usr/local/bin/

cd ../../convbin/gcc
make
sudo cp convbin /usr/local/bin/

# Optional: rnx2rtkp fuer lokale PPP
cd ../../rnx2rtkp/gcc
make
sudo cp rnx2rtkp /usr/local/bin/

# Aufraumen
cd /home/user
rm -rf RTKLIB

# Verifizieren
str2str --help 2>&1 | head -3
convbin --help 2>&1 | head -3
```

### 2.4 Log-Verzeichnis anlegen

```bash
sudo mkdir -p /var/log/gnss
sudo chown user:user /var/log/gnss
```

---

## Phase 3: USB-Geraete einrichten

### 3.1 USB Hub anschliessen

1. Pi herunterfahren: `sudo shutdown -h now`
2. USB Hub ueber OTG-Adapter an Pi Data-Port anschliessen
3. ByNav C2-M2X an Hub anschliessen
4. Pi starten (Power-Kabel einstecken)

### 3.2 USB-Geraete pruefen

```bash
# USB-Geraete auflisten
lsusb
# Erwartete Ausgabe: "1a86:55d2 QinHeng Electronics" (ByNav C2-M2X)

# Serielle Ports pruefen
ls -la /dev/ttyACM*
# Erwartete Ausgabe: ttyACM0, ttyACM1, (ttyACM2), ttyACM3
```

### 3.3 udev-Regeln installieren

```bash
sudo tee /etc/udev/rules.d/99-gnss.rules << 'UDEV_EOF'
# ByNav C2-M2X USB-Serial (QinHeng CH34x Dual Serial)
# Serial: <DEINE_SERIENNUMMER> — Port 0 = Daten, Port 2 = Monitoring
SUBSYSTEM=="tty", ATTRS{idVendor}=="1a86", ATTRS{idProduct}=="55d2", ATTRS{serial}=="<DEINE_SERIENNUMMER>", ENV{ID_USB_INTERFACE_NUM}=="00", SYMLINK+="c2m2x", MODE="0666"
SUBSYSTEM=="tty", ATTRS{idVendor}=="1a86", ATTRS{idProduct}=="55d2", ATTRS{serial}=="<DEINE_SERIENNUMMER>", ENV{ID_USB_INTERFACE_NUM}=="02", SYMLINK+="c2m2x_port2", MODE="0666"

# Fallback ohne Serial-Nummer (falls sich die Nummer aendert)
SUBSYSTEM=="tty", ENV{ID_VENDOR_ID}=="1a86", ENV{ID_MODEL_ID}=="55d2", ENV{ID_USB_INTERFACE_NUM}=="00", SYMLINK+="c2m2x", MODE="0666"
SUBSYSTEM=="tty", ENV{ID_VENDOR_ID}=="1a86", ENV{ID_MODEL_ID}=="55d2", ENV{ID_USB_INTERFACE_NUM}=="02", SYMLINK+="c2m2x_port2", MODE="0666"

# u-Blox GNSS Receiver (optional, fuer MAX-F10S)
SUBSYSTEM=="tty", ATTRS{idVendor}=="1546", ATTRS{idProduct}=="01a8", SYMLINK+="ublox", MODE="0666"

# FTDI FT4232H fuer MIKROE Click Logger / u-blox MAX-F10S (optional)
SUBSYSTEM=="tty", ATTRS{idVendor}=="1546", ATTRS{idProduct}=="050f", ENV{ID_USB_INTERFACE_NUM}=="02", SYMLINK+="ublox_f10s", MODE="0666"
UDEV_EOF

sudo udevadm control --reload-rules
sudo udevadm trigger

# Pruefen ob Symlinks erstellt wurden
ls -la /dev/c2m2x /dev/c2m2x_port2 2>/dev/null
```

---

## Phase 4: Scripts installieren

### 4.1 Scripts vom Entwicklungs-PC kopieren

Auf dem Windows-PC (oder per SCP vom Notebook):

```bash
# Vom Windows-PC aus (PowerShell oder Git Bash):
SRC="/pfad/zum/repo/server"
PI="user@gnss-base.local"

scp "$SRC/bynav_proxy.py" "$PI:/tmp/"
scp "$SRC/rtcm_merger.py" "$PI:/tmp/"
scp "$SRC/c2m2x_base_config.sh" "$PI:/tmp/"
scp "$SRC/gnss-health-check.sh" "$PI:/tmp/"
scp "$SRC/gnss-restart-all.sh" "$PI:/tmp/"
scp "$SRC/gnss_status.sh" "$PI:/tmp/"
scp "$SRC/c2m2x_log_raw.sh" "$PI:/tmp/"
scp "$SRC/c2m2x_status.sh" "$PI:/tmp/"
```

### 4.2 Scripts installieren (auf dem Pi)

```bash
sudo cp /tmp/{bynav_proxy.py,rtcm_merger.py} /usr/local/bin/
sudo cp /tmp/{c2m2x_base_config.sh,gnss-health-check.sh,gnss-restart-all.sh} /usr/local/bin/
sudo cp /tmp/{gnss_status.sh,c2m2x_log_raw.sh,c2m2x_status.sh} /usr/local/bin/
sudo chmod +x /usr/local/bin/{bynav_proxy.py,rtcm_merger.py}
sudo chmod +x /usr/local/bin/{c2m2x_base_config,gnss-health-check,gnss-restart-all,gnss_status,c2m2x_log_raw,c2m2x_status}.sh
```

---

## Phase 5: BKG-Zugangsdaten

```bash
sudo tee /etc/gnss-bkg-credentials.env << 'EOF'
BKG_NTRIP_URL=ntrip://<BKG_USER>:<BKG_PASSWORD>@products.igs-ip.net:2101/BCEP00BKG0
EOF
sudo chmod 600 /etc/gnss-bkg-credentials.env
```

---

## Phase 6: systemd Services installieren

Die Service-Dateien liegen vorbereitet im Verzeichnis `services/`.
Vom Windows-PC auf den Pi kopieren:

```bash
# Windows-PC:
SRC="/pfad/zum/repo/RaspberryPiZero2W/services"
PI="user@gnss-base.local"

scp "$SRC"/*.service "$PI:/tmp/"
```

Auf dem Pi installieren:

```bash
sudo cp /tmp/gnss-*.service /etc/systemd/system/
sudo systemctl daemon-reload
```

### Services aktivieren

```bash
sudo systemctl enable \
    gnss-proxy \
    gnss-caster \
    gnss-bkg-ephem \
    gnss-merger \
    gnss-c2m2x-init

# Starten in korrekter Reihenfolge:
sudo systemctl start gnss-proxy
sleep 2
sudo systemctl start gnss-caster gnss-bkg-ephem
sleep 2
sudo systemctl start gnss-merger
```

---

## Phase 7: Health-Check Cron

```bash
# Crontab bearbeiten
sudo crontab -l 2>/dev/null > /tmp/crontab_backup
echo "*/5 * * * * /usr/local/bin/gnss-health-check.sh" | sudo tee -a /tmp/crontab_backup
sudo crontab /tmp/crontab_backup
sudo crontab -l   # Verifizieren
```

---

## Phase 8: Netzwerk-Konfiguration

### 8.1 Statische IP setzen (empfohlen)

In der FritzBox:
1. Heimnetz → Netzwerk → gnss-base
2. "Diesem Geraet immer die gleiche IP zuweisen" aktivieren
3. IP festlegen, z.B. **192.168.1.50** (oder freie IP)

### 8.2 SSH-Key einrichten (fuer passwortlosen Zugang)

Auf dem Windows-PC:
```bash
ssh-copy-id user@gnss-base.local
```

### 8.3 WireGuard VPN (optional, fuer Fernzugriff)

Falls der Pi auch ueber VPN erreichbar sein soll:
```bash
sudo apt install -y wireguard
# WireGuard-Config von FritzBox exportieren und einrichten
```

---

## Phase 9: Verifizierung

### 9.1 Service-Status

```bash
systemctl status gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem
```

Alle 4 muessen `active (running)` zeigen.

### 9.2 Datenfluss pruefen

```bash
# RTCM3-Daten auf Port 2102?
timeout 5 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | wc -c
# Muss > 0 sein (typisch: 5000-15000 Bytes in 5 Sekunden)

# Hex-Dump der ersten Bytes
timeout 2 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | xxd | head -5
# Muss mit d3 beginnen (RTCM3 Preamble)
```

### 9.3 ByNav-Status

```bash
# Monitoring-Port lesen
timeout 3 cat /dev/c2m2x_port2
# Sollte BESTPOSA + GPGGA ausgeben
```

### 9.4 Von der Android-App testen

1. App oeffnen
2. NTRIP-Server auf die neue Pi-IP aendern (z.B. 192.168.1.50:2102)
3. Verbindung herstellen
4. RTCM-Datenfluss pruefen

### 9.5 Vollstaendiger Health-Check

```bash
sudo /usr/local/bin/gnss-health-check.sh
sudo /usr/local/bin/gnss_status.sh
```

---

## Phase 10: Haeartung fuer 24/7-Betrieb

### 10.1 SD-Karten-Schonung (Log-Rotation)

```bash
sudo tee /etc/logrotate.d/gnss << 'EOF'
/var/log/gnss/*.rtcm3 {
    daily
    rotate 7
    compress
    missingok
    notifempty
}
/var/log/gnss/health-check.log {
    weekly
    rotate 4
    compress
    missingok
    notifempty
}
EOF
```

### 10.2 tmpfs fuer haeufige Schreibzugriffe

```bash
# /tmp und /var/log im RAM halten (SD-Karte schonen)
echo "tmpfs /tmp tmpfs defaults,noatime,nosuid,size=50M 0 0" | sudo tee -a /etc/fstab
echo "tmpfs /var/log tmpfs defaults,noatime,nosuid,size=50M 0 0" | sudo tee -a /etc/fstab

# ACHTUNG: Logs gehen bei Reboot verloren!
# RTCM-Logs (/var/log/gnss/) alternativ auf USB-Stick oder abschalten
```

### 10.3 Watchdog aktivieren

```bash
# Hardware-Watchdog des BCM2710 aktivieren
sudo apt install -y watchdog
echo "dtparam=watchdog=on" | sudo tee -a /boot/config.txt

sudo tee /etc/watchdog.conf << 'EOF'
watchdog-device = /dev/watchdog
watchdog-timeout = 15
max-load-1 = 24
temperature-sensor = /sys/class/thermal/thermal_zone0/temp
max-temperature = 80
EOF
sudo systemctl enable watchdog
```

### 10.4 Swap deaktivieren (SD-Karten-Schonung)

```bash
sudo dphys-swapfile swapoff
sudo dphys-swapfile uninstall
sudo systemctl disable dphys-swapfile
```

---

## Unterschiede zum Notebook (.22)

| Aspekt | Notebook | Pi Zero 2 W |
|--------|----------|-------------|
| Hostname | debian / <alte-IP> | gnss-base / neue IP |
| WLAN-Interface | wlp0s20f3 | wlan0 |
| USB | Direkt | Ueber powered Hub + OTG |
| RAM | 8+ GB | 512 MB (reicht) |
| Strom | Netzteil ~60W | ~2-3W (Pi + Hub) |
| gnss-monitor | Rust TUI | Muss fuer ARM cross-kompiliert werden |
| PPP-Verarbeitung | Lokal (rnx2rtkp) | Moeglich aber langsam — besser auf PC |

## Wichtige Regeln (aus Memory)

- **NIEMALS `FRESET`** auf dem ByNav ausfuehren!
- **Port 2102** MUSS auf 0.0.0.0 bleiben (App-Zugriff)
- **Navigation** muss auf dem Phone laufen fuer GPS Fix
- **ECEF-Koordinaten** muessen konsistent sein in: ByNav, str2str (-p), App (rtklib_jni.c)
- **Service-Reihenfolge:** proxy → caster + bkg-ephem → merger

## Bei Problemen

```bash
# Alle Services neustarten
sudo /usr/local/bin/gnss-restart-all.sh

# Journal lesen
journalctl -u gnss-proxy -f
journalctl -u gnss-caster -f
journalctl -u gnss-merger -f
journalctl -u gnss-bkg-ephem -f

# USB-Geraete pruefen
lsusb
ls -la /dev/c2m2x*
dmesg | tail -20
```
