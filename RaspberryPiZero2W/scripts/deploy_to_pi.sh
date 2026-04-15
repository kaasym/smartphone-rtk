#!/bin/bash
# Deploy-Script: Kopiert alle Dateien vom Windows-PC auf den Raspberry Pi Zero 2 W
# Ausfuehren auf dem Windows-PC (Git Bash oder WSL)
#
# Benutzung: ./deploy_to_pi.sh [PI_HOST]
# Beispiel:  ./deploy_to_pi.sh user@gnss-base.local
#            ./deploy_to_pi.sh user@192.168.1.50

set -e

PI="${1:-user@gnss-base.local}"
BASEDIR="$(cd "$(dirname "$0")/.." && pwd)"
# Pfad zu den portierten Server-Scripten (aus dem Repo: server/)
BACKUP="$(cd "$BASEDIR/../server" && pwd)"

echo "=== GNSS Base Station Deploy ==="
echo "Ziel: $PI"
echo "Quellen:"
echo "  Services:  $BASEDIR/services/"
echo "  Config:    $BASEDIR/config/"
echo "  Scripts:   $BACKUP/"
echo ""

# Pruefen ob Pi erreichbar ist
echo "[1/6] Pruefe SSH-Verbindung..."
ssh -o ConnectTimeout=5 "$PI" "echo 'OK: $(hostname), $(uname -m)'" || {
    echo "FEHLER: $PI nicht erreichbar!"
    exit 1
}

# Scripts kopieren
echo "[2/6] Kopiere Python-Scripts und Shell-Scripts..."
scp "$BACKUP/bynav_proxy.py" "$PI:/tmp/"
scp "$BACKUP/rtcm_merger.py" "$PI:/tmp/"
scp "$BACKUP/c2m2x_base_config.sh" "$PI:/tmp/"
scp "$BACKUP/gnss-health-check.sh" "$PI:/tmp/"
scp "$BACKUP/gnss-restart-all.sh" "$PI:/tmp/"
scp "$BACKUP/gnss_status.sh" "$PI:/tmp/"
scp "$BACKUP/c2m2x_log_raw.sh" "$PI:/tmp/"
scp "$BACKUP/c2m2x_status.sh" "$PI:/tmp/"

# Service-Dateien kopieren
echo "[3/6] Kopiere systemd Service-Dateien..."
scp "$BASEDIR/services/"*.service "$PI:/tmp/"

# Config-Dateien kopieren
echo "[4/6] Kopiere Config-Dateien..."
scp "$BASEDIR/config/99-gnss.rules" "$PI:/tmp/"
scp "$BASEDIR/config/logrotate-gnss" "$PI:/tmp/"

# Setup-Script kopieren und ausfuehren
echo "[5/6] Kopiere Setup-Script..."
scp "$BASEDIR/scripts/setup_on_pi.sh" "$PI:/tmp/"

echo "[6/6] Fertig! Dateien liegen in /tmp/ auf dem Pi."
echo ""
echo "Naechster Schritt: SSH auf den Pi und Setup ausfuehren:"
echo "  ssh $PI"
echo "  sudo bash /tmp/setup_on_pi.sh"
