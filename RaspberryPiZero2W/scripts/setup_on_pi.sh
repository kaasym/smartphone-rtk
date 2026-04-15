#!/bin/bash
# Setup-Script: Wird AUF dem Raspberry Pi ausgefuehrt (als root)
# Installiert alle GNSS-Services, Scripts, udev-Regeln
#
# Benutzung: sudo bash /tmp/setup_on_pi.sh

set -e

echo "=========================================="
echo " GNSS Basisstation — Pi Zero 2 W Setup"
echo "=========================================="
echo ""

# Pruefen ob root
if [ "$EUID" -ne 0 ]; then
    echo "FEHLER: Bitte als root ausfuehren (sudo bash $0)"
    exit 1
fi

# Pruefen ob Dateien vorhanden
for f in bynav_proxy.py rtcm_merger.py gnss-proxy.service gnss-caster.service gnss-merger.service gnss-bkg-ephem.service 99-gnss.rules; do
    if [ ! -f "/tmp/$f" ]; then
        echo "FEHLER: /tmp/$f fehlt! Erst deploy_to_pi.sh ausfuehren."
        exit 1
    fi
done

echo "[1/8] Pakete installieren..."
apt update
apt install -y build-essential git python3 socat curl bc jq vim tmux usbutils rsync

echo "[2/8] RTKLIB kompilieren (str2str, convbin)..."
if [ ! -f /usr/local/bin/str2str ]; then
    cd /home/user
    git clone -b demo5 https://github.com/rtklibexplorer/RTKLIB.git
    cd RTKLIB/app/consapp/str2str/gcc
    make
    cp str2str /usr/local/bin/
    cd ../../convbin/gcc
    make
    cp convbin /usr/local/bin/
    cd ../../rnx2rtkp/gcc
    make
    cp rnx2rtkp /usr/local/bin/
    cd /home/user
    rm -rf RTKLIB
    echo "  str2str: $(str2str 2>&1 | head -1 || true)"
else
    echo "  str2str bereits vorhanden, ueberspringe."
fi

echo "[3/8] Scripts installieren..."
cp /tmp/bynav_proxy.py /usr/local/bin/
cp /tmp/rtcm_merger.py /usr/local/bin/
cp /tmp/c2m2x_base_config.sh /usr/local/bin/
cp /tmp/gnss-health-check.sh /usr/local/bin/
cp /tmp/gnss-restart-all.sh /usr/local/bin/
cp /tmp/gnss_status.sh /usr/local/bin/
cp /tmp/c2m2x_log_raw.sh /usr/local/bin/
cp /tmp/c2m2x_status.sh /usr/local/bin/
chmod +x /usr/local/bin/bynav_proxy.py
chmod +x /usr/local/bin/rtcm_merger.py
chmod +x /usr/local/bin/c2m2x_base_config.sh
chmod +x /usr/local/bin/gnss-health-check.sh
chmod +x /usr/local/bin/gnss-restart-all.sh
chmod +x /usr/local/bin/gnss_status.sh
chmod +x /usr/local/bin/c2m2x_log_raw.sh
chmod +x /usr/local/bin/c2m2x_status.sh

echo "[4/8] udev-Regeln installieren..."
cp /tmp/99-gnss.rules /etc/udev/rules.d/
udevadm control --reload-rules
udevadm trigger

echo "[5/8] systemd Services installieren..."
cp /tmp/gnss-proxy.service /etc/systemd/system/
cp /tmp/gnss-caster.service /etc/systemd/system/
cp /tmp/gnss-bkg-ephem.service /etc/systemd/system/
cp /tmp/gnss-merger.service /etc/systemd/system/
cp /tmp/gnss-c2m2x-init.service /etc/systemd/system/
cp /tmp/gnss-bkg-feed.service /etc/systemd/system/
cp /tmp/gnss-health-check.service /etc/systemd/system/
systemctl daemon-reload

echo "[6/8] Log-Verzeichnis und Logrotation..."
mkdir -p /var/log/gnss
chown user:user /var/log/gnss
cp /tmp/logrotate-gnss /etc/logrotate.d/gnss

echo "[7/8] BKG-Zugangsdaten..."
if [ ! -f /etc/gnss-bkg-credentials.env ]; then
    echo "  WARNUNG: /etc/gnss-bkg-credentials.env fehlt!"
    echo "  Bitte manuell erstellen:"
    echo "    sudo tee /etc/gnss-bkg-credentials.env << 'EOF'"
    echo "    BKG_NTRIP_URL=ntrip://USER:PASS@products.igs-ip.net:2101/BCEP00BKG0"
    echo "    EOF"
    echo "    sudo chmod 600 /etc/gnss-bkg-credentials.env"
else
    echo "  Bereits vorhanden."
fi

echo "[8/8] Crontab (Health-Check alle 5 Minuten)..."
if ! crontab -l 2>/dev/null | grep -q "gnss-health-check"; then
    (crontab -l 2>/dev/null; echo "*/5 * * * * /usr/local/bin/gnss-health-check.sh") | crontab -
    echo "  Cron-Job eingerichtet."
else
    echo "  Bereits vorhanden."
fi

echo ""
echo "=========================================="
echo " Setup abgeschlossen!"
echo "=========================================="
echo ""
echo "Naechste Schritte:"
echo "  1. BKG-Zugangsdaten setzen (falls noch nicht geschehen)"
echo "  2. USB Hub + ByNav C2-M2X anschliessen"
echo "  3. Pruefen: ls -la /dev/c2m2x /dev/c2m2x_port2"
echo "  4. Services aktivieren und starten:"
echo "     sudo systemctl enable gnss-proxy gnss-caster gnss-bkg-ephem gnss-merger gnss-c2m2x-init"
echo "     sudo systemctl start gnss-proxy"
echo "     sleep 2"
echo "     sudo systemctl start gnss-caster gnss-bkg-ephem"
echo "     sleep 2"
echo "     sudo systemctl start gnss-merger"
echo "  5. Verifizieren:"
echo "     systemctl status gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem"
echo "     timeout 5 bash -c 'cat < /dev/tcp/127.0.0.1/2102' | wc -c"
echo ""
echo "  App-Verbindung: NTRIP-Server auf neue Pi-IP aendern!"
