#!/bin/bash
#===============================================================================
# c2m2x_base_config.sh - ByNav C2-M2X als RTK-Basisstation konfigurieren
# Kommuniziert über USB-Serial (/dev/c2m2x)
#===============================================================================

set -euo pipefail

C2M2X_DEV="${C2M2X_DEV:-/dev/c2m2x}"
# ECEF base station coordinates (metres, WGS84). REPLACE these with your
# own values, determined via 24 h static observation + PPP (e.g. CSRS-PPP).
ECEF_X="${ECEF_X:-0.0}"   # <BASE_ECEF_X>
ECEF_Y="${ECEF_Y:-0.0}"   # <BASE_ECEF_Y>
ECEF_Z="${ECEF_Z:-0.0}"   # <BASE_ECEF_Z>
RTCM_RESOLUTION="${RTCM_RESOLUTION:-MSM4}"
DRY_RUN=false

usage() {
    echo "Verwendung: $0 [OPTIONEN]"
    echo "  -x ECEF_X      X-Koordinate (Standard: $ECEF_X)"
    echo "  -y ECEF_Y      Y-Koordinate (Standard: $ECEF_Y)"
    echo "  -z ECEF_Z      Z-Koordinate (Standard: $ECEF_Z)"
    echo "  --dev DEVICE    Serielles Device (Standard: $C2M2X_DEV)"
    echo "  --msm7          MSM7 statt MSM4"
    echo "  --dry-run       Nur anzeigen"
    echo "  -h, --help      Hilfe"
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -x)        ECEF_X="$2"; shift 2 ;;
        -y)        ECEF_Y="$2"; shift 2 ;;
        -z)        ECEF_Z="$2"; shift 2 ;;
        --dev)     C2M2X_DEV="$2"; shift 2 ;;
        --msm7)    RTCM_RESOLUTION="MSM7"; shift ;;
        --dry-run) DRY_RUN=true; shift ;;
        -h|--help) usage; exit 0 ;;
        *)         echo "Unbekannte Option: $1"; usage; exit 1 ;;
    esac
done

if [[ "$RTCM_RESOLUTION" == "MSM7" ]]; then
    RTCM_GPS="RTCM1077"; RTCM_GLO="RTCM1087"
    RTCM_GAL="RTCM1097"; RTCM_BDS="RTCM1127"
else
    RTCM_GPS="RTCM1074"; RTCM_GLO="RTCM1084"
    RTCM_GAL="RTCM1094"; RTCM_BDS="RTCM1124"
fi

# Befehle: RTCM-Ausgabe auf COM1 (= /dev/c2m2x, Serial Port 1)
COMMANDS=(
    "UNLOGALL COM1"
    "FIX POSITION ${ECEF_X} ${ECEF_Y} ${ECEF_Z}"
    "LOG COM1 ${RTCM_GPS} ONTIME 1"
    "LOG COM1 ${RTCM_GLO} ONTIME 1"
    "LOG COM1 ${RTCM_GAL} ONTIME 1"
    "LOG COM1 ${RTCM_BDS} ONTIME 1"
    "LOG COM1 RTCM1005 ONTIME 10"
    "LOG COM1 RTCM1033 ONTIME 10"
    "LOG COM1 RTCM1230 ONTIME 10"
    "SAVECONFIG"
)

# Monitoring auf COM2 (/dev/c2m2x_port2)
MONITOR_COMMANDS=(
    "UNLOGALL COM2"
    "LOG COM2 BESTPOSA ONTIME 1"
    "LOG COM2 GPGGA ONTIME 1"
    "SAVECONFIG"
)

if [[ "$DRY_RUN" == true ]]; then
    echo "=== DRY RUN ==="
    echo "Device: $C2M2X_DEV"
    echo "Position: ECEF ${ECEF_X} ${ECEF_Y} ${ECEF_Z}"
    echo "RTCM: ${RTCM_RESOLUTION}"
    echo ""
    echo "--- COM1 (RTCM) ---"
    printf %sn "${COMMANDS[@]}"
    echo "--- COM2 (Monitor) ---"
    printf %sn "${MONITOR_COMMANDS[@]}"
    exit 0
fi

# Device prüfen
if [[ ! -e "$C2M2X_DEV" ]]; then
    echo "[ERROR] Device nicht gefunden: $C2M2X_DEV"
    echo "[INFO]  Verfügbare Geräte: $(ls /dev/ttyACM* /dev/c2m2x* 2>/dev/null | tr n  )"
    exit 1
fi

echo "[INFO] Konfiguriere C2-M2X über $C2M2X_DEV"
echo "[INFO] Position: ECEF ${ECEF_X} ${ECEF_Y} ${ECEF_Z}"
echo "[INFO] RTCM: ${RTCM_RESOLUTION}"
echo ""

# Befehle senden
send_cmd() {
    echo "$1" > "$C2M2X_DEV"
    sleep 0.3
}

echo "[INFO] Sende RTCM-Konfiguration (COM1)..."
for cmd in "${COMMANDS[@]}"; do
    echo "  > $cmd"
    send_cmd "$cmd"
done

echo ""
echo "[INFO] Sende Monitoring-Konfiguration (COM2)..."
for cmd in "${MONITOR_COMMANDS[@]}"; do
    echo "  > $cmd"
    send_cmd "$cmd"
done

echo ""
echo "=========================================="
echo " C2-M2X Basisstation konfiguriert"
echo "=========================================="
echo "  ECEF: ${ECEF_X} ${ECEF_Y} ${ECEF_Z}"
echo "  RTCM: ${RTCM_RESOLUTION} auf COM1 ($C2M2X_DEV)"
echo "  Monitor: BESTPOSA+GPGGA auf COM2 (/dev/c2m2x_port2)"
echo ""
echo "  RTCM prüfen:  timeout 5 cat $C2M2X_DEV | xxd | head -5"
echo "  Monitor:       cat /dev/c2m2x_port2"
echo ""
echo "  WICHTIG: ECEF nach PPP-Auswertung aktualisieren!"
echo "    c2m2x_base_config.sh -x <X> -y <Y> -z <Z>"
