#!/bin/bash
#===============================================================================
# c2m2x_log_raw.sh - Rohdaten vom C2-M2X loggen für PPP-Auswertung
# Verwendet USB-Serial (/dev/c2m2x_port2) für Rohdaten
#===============================================================================

set -euo pipefail

C2M2X_CMD="${C2M2X_CMD:-/dev/c2m2x}"
C2M2X_DATA="${C2M2X_DATA:-/dev/c2m2x_port2}"
LOG_DIR="/var/log/gnss"
RINEX_DIR="/var/log/gnss/rinex"
DURATION=$((24 * 3600))
CONVERT_ONLY=""

usage() {
    echo "Verwendung: $0 [OPTIONEN]"
    echo "  --duration SECS    Dauer in Sekunden (Standard: 86400 = 24h)"
    echo "  --convert-only FILE  Nur RINEX-Konvertierung"
    echo "  -h, --help         Hilfe"
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --duration)      DURATION="$2"; shift 2 ;;
        --convert-only)  CONVERT_ONLY="$2"; shift 2 ;;
        -h|--help)       usage; exit 0 ;;
        *)               echo "Unbekannte Option: $1"; usage; exit 1 ;;
    esac
done

mkdir -p "$LOG_DIR" "$RINEX_DIR"

# Nur konvertieren
if [[ -n "$CONVERT_ONLY" ]]; then
    if [[ ! -f "$CONVERT_ONLY" ]]; then
        echo "[ERROR] Datei nicht gefunden: $CONVERT_ONLY"
        exit 1
    fi
    BASENAME=$(basename "$CONVERT_ONLY" .bin)
    echo "[INFO] Konvertiere $CONVERT_ONLY nach RINEX..."
    convbin "$CONVERT_ONLY" -r oem4 \
        -o "$RINEX_DIR/${BASENAME}.obs" \
        -n "$RINEX_DIR/${BASENAME}.nav" 2>&1 || \
    convbin "$CONVERT_ONLY" -r rtcm3 \
        -o "$RINEX_DIR/${BASENAME}.obs" \
        -n "$RINEX_DIR/${BASENAME}.nav" 2>&1
    echo "[INFO] RINEX-Dateien:"
    ls -la "$RINEX_DIR/${BASENAME}"* 2>/dev/null
    echo "[INFO] Einreichen bei: https://webapp.csrs-scrs.nrcan-rncan.gc.ca/geod/tools-outils/ppp.php"
    exit 0
fi

# Geräte prüfen
for dev in "$C2M2X_CMD" "$C2M2X_DATA"; do
    if [[ ! -e "$dev" ]]; then
        echo "[ERROR] Device nicht gefunden: $dev"
        exit 1
    fi
done

TIMESTAMP=$(date +%Y%m%d_%H%M%S)
RAW_FILE="$LOG_DIR/raw_${TIMESTAMP}.bin"
DURATION_H=$(echo "scale=1; $DURATION / 3600" | bc 2>/dev/null || echo "$((DURATION/3600))")

echo "[INFO] Starte Rohdaten-Aufzeichnung"
echo "  Datei:  $RAW_FILE"
echo "  Dauer:  ${DURATION_H}h (${DURATION}s)"
echo "  CMD:    $C2M2X_CMD"
echo "  DATA:   $C2M2X_DATA"
echo ""

# Rohdaten-Logging auf COM2 (/dev/c2m2x_port2) konfigurieren
echo "[INFO] Konfiguriere Rohdaten-Logging auf COM2..."
for cmd in \
    "UNLOGALL COM2" \
    "LOG COM2 RANGECMPB ONTIME 1" \
    "LOG COM2 RAWEPHEMB ONCHANGED" \
    "LOG COM2 GLOEPHEMERISB ONCHANGED" \
    "LOG COM2 GALEPHEMERISB ONCHANGED" \
    "LOG COM2 BDSEPHEMERISB ONCHANGED" \
    "LOG COM2 QZSSEPHEMERISB ONCHANGED"
do
    echo "$cmd" > "$C2M2X_CMD"
    sleep 0.3
done

echo "[INFO] Aufzeichnung läuft... (Ctrl+C zum Abbrechen)"

# Daten aufzeichnen
cat "$C2M2X_DATA" > "$RAW_FILE" &
RECORD_PID=$!

cleanup() {
    echo ""
    echo "[INFO] Stoppe Aufzeichnung..."
    kill $RECORD_PID 2>/dev/null || true
    wait $RECORD_PID 2>/dev/null || true

    # Logging stoppen
    for cmd in \
        "UNLOG COM2 RANGECMPB" \
        "UNLOG COM2 RAWEPHEMB" \
        "UNLOG COM2 GLOEPHEMERISB" \
        "UNLOG COM2 GALEPHEMERISB" \
        "UNLOG COM2 BDSEPHEMERISB" \
        "UNLOG COM2 QZSSEPHEMERISB"
    do
        echo "$cmd" > "$C2M2X_CMD"
        sleep 0.2
    done

    SIZE=$(du -h "$RAW_FILE" 2>/dev/null | cut -f1)
    echo ""
    echo "=========================================="
    echo " Aufzeichnung beendet"
    echo "=========================================="
    echo "  Datei: $RAW_FILE"
    echo "  Größe: $SIZE"
    echo ""
    echo "[INFO] RINEX konvertieren:"
    echo "  c2m2x_log_raw.sh --convert-only $RAW_FILE"
}

trap cleanup EXIT INT TERM

# Warte auf Timeout mit Fortschritt
ELAPSED=0
while kill -0 $RECORD_PID 2>/dev/null && [[ $ELAPSED -lt $DURATION ]]; do
    sleep 300
    ELAPSED=$((ELAPSED + 300))
    SIZE=$(du -h "$RAW_FILE" 2>/dev/null | cut -f1)
    REMAINING=$(( (DURATION - ELAPSED) / 60 ))
    echo "[INFO] ${SIZE} aufgezeichnet, noch ${REMAINING} Minuten"
done

kill $RECORD_PID 2>/dev/null || true
