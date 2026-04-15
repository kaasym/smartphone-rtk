#!/bin/bash
#===============================================================================
# c2m2x_status.sh - C2-M2X Status-Check (USB-Serial)
#===============================================================================

C2M2X_CMD="${C2M2X_CMD:-/dev/c2m2x}"
C2M2X_MON="${C2M2X_MON:-/dev/c2m2x_port2}"
WATCH=false

[[ "${1:-}" == "--watch" ]] && WATCH=true

echo "=========================================="
echo " C2-M2X Status"
echo "=========================================="
echo ""

# 1. USB-Geräte
echo "[1/4] USB-Geräte"
for dev in /dev/c2m2x /dev/c2m2x_port2 /dev/ublox; do
    if [[ -e "$dev" ]]; then
        echo "  ✓ $dev -> $(readlink -f $dev)"
    else
        echo "  ✗ $dev NICHT vorhanden"
    fi
done
echo ""

# 2. Firmware
echo "[2/4] Firmware-Version"
echo "LOG VERSION ONCE" > "$C2M2X_CMD"
sleep 1
timeout 3 cat "$C2M2X_MON" 2>/dev/null | grep -i "VER\|version" | head -3 | while read -r l; do echo "  $l"; done
echo ""

# 3. Position
echo "[3/4] Aktuelle Position"
timeout 5 cat "$C2M2X_MON" 2>/dev/null | grep -i "BESTPOSA" | head -1 | while read -r l; do
    # Extrahiere Status
    if echo "$l" | grep -q "SOL_COMPUTED"; then
        echo "  ✓ Position berechnet"
    elif echo "$l" | grep -q "INSUFFICIENT_OBS"; then
        echo "  ⚠ Kein Fix (zu wenig Satelliten)"
    else
        echo "  ? $l"
    fi
done
echo ""

# 4. NTRIP-Caster
echo "[4/4] NTRIP-Caster"
if systemctl is-active --quiet gnss-caster 2>/dev/null; then
    echo "  ✓ gnss-caster aktiv"
    curl -s http://localhost:2101/ 2>/dev/null | head -3 | while read -r l; do echo "    $l"; done
else
    echo "  - gnss-caster nicht aktiv"
fi
echo ""

# Watch-Modus
if [[ "$WATCH" == true ]]; then
    echo "=== Monitoring (Ctrl+C = Stop) ==="
    cat "$C2M2X_MON" | while read -r line; do
        echo "$(date +%H:%M:%S) $line"
    done
fi
