# Checkliste: Pi Zero 2 W Inbetriebnahme

Abhaken wenn erledigt:

## Vor Lieferung (am PC vorbereiten)
- [ ] Raspberry Pi Imager herunterladen
- [ ] WLAN-SSID und Passwort bereithalten
- [ ] SSH-Key bereithalten (oder neuen erstellen)

## Hardware zusammenbauen
- [ ] microSD flashen (Raspberry Pi OS Lite 64-bit, Hostname: gnss-base, User: user, WLAN konfiguriert, SSH aktiv)
- [ ] microSD in Pi einsetzen
- [ ] Kuehlkoerper aufkleben (falls vorhanden)
- [ ] Pi in Gehaeuse einbauen (falls vorhanden)
- [ ] Power-Kabel an Pi (links: Power) → Pi bootet
- [ ] Warten bis Pi im WLAN sichtbar (FritzBox oder ping gnss-base.local)
- [ ] SSH testen: `ssh user@gnss-base.local`

## Software-Setup
- [ ] `deploy_to_pi.sh user@gnss-base.local` ausfuehren (kopiert alle Dateien)
- [ ] SSH auf Pi: `sudo bash /tmp/setup_on_pi.sh` (installiert alles)
- [ ] BKG-Zugangsdaten setzen: `sudo tee /etc/gnss-bkg-credentials.env`
- [ ] Pi herunterfahren: `sudo shutdown -h now`

## USB-Hardware anschliessen
- [ ] USB OTG Adapter an Pi Data-Port (rechts) stecken
- [ ] Powered USB Hub an OTG Adapter
- [ ] Hub-Netzteil anschliessen
- [ ] ByNav C2-M2X an Hub anschliessen
- [ ] [optional] MIKROE Click Logger / u-blox MAX-F10S an Hub
- [ ] Pi Power-Kabel anschliessen → bootet

## Verifizierung
- [ ] SSH verbinden
- [ ] USB pruefen: `lsusb` (ByNav muss sichtbar sein)
- [ ] udev pruefen: `ls -la /dev/c2m2x /dev/c2m2x_port2`
- [ ] Services aktivieren: `sudo systemctl enable gnss-proxy gnss-caster gnss-bkg-ephem gnss-merger gnss-c2m2x-init`
- [ ] Services starten (Reihenfolge beachten!):
  ```
  sudo systemctl start gnss-proxy && sleep 2
  sudo systemctl start gnss-caster gnss-bkg-ephem && sleep 2
  sudo systemctl start gnss-merger
  ```
- [ ] Status pruefen: `systemctl status gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem`
- [ ] Datenfluss: `timeout 5 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | wc -c` (muss > 0)
- [ ] ByNav pruefen: `timeout 3 cat /dev/c2m2x_port2` (BESTPOSA + GPGGA)
- [ ] Health-Check: `sudo /usr/local/bin/gnss-health-check.sh`

## App-Verbindung
- [ ] Statische IP fuer Pi in FritzBox setzen
- [ ] In GNSS RTK App: NTRIP-Server-IP auf neue Pi-IP aendern
- [ ] RTK-Verbindung testen
- [ ] Navigation starten (Google Maps) → RTK Fix pruefen

## Haertung (optional, empfohlen fuer 24/7)
- [ ] Swap deaktivieren: `sudo dphys-swapfile swapoff && sudo dphys-swapfile uninstall`
- [ ] Watchdog aktivieren (siehe SETUP.md Phase 10.3)
- [ ] Log-Rotation pruefen: `logrotate -d /etc/logrotate.d/gnss`
- [ ] SSH-Key auf Pi hinterlegen: `ssh-copy-id user@gnss-base.local`
- [ ] [optional] WireGuard VPN einrichten

## Altes Notebook
- [ ] GNSS-Services auf Notebook stoppen (wenn Pi stabil laeuft)
- [ ] Notebook als Backup behalten oder anderweitig nutzen
