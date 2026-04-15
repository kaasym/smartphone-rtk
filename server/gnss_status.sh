#!/bin/bash
#===============================================================================
# gnss_status.sh - Vollständiger GNSS/RTK Infrastruktur-Status
#
# Prüft alle internen und externen Verbindungen und Funktionen,
# zeigt Fehlerdiagnose und Lösungsvorschläge an.
#
# Aufruf:  gnss_status.sh           # Einmalige Prüfung
#          gnss_status.sh --watch    # Kontinuierlich (alle 30s)
#          gnss_status.sh --json     # Maschinenlesbare Ausgabe
#===============================================================================

set -euo pipefail

WATCH=false
JSON=false
C2M2X_CMD="${C2M2X_CMD:-/dev/c2m2x_port2}"
NTRIP_PORT=2101
BKG_HOST="products.igs-ip.net"
BKG_PORT=2101
# BKG NTRIP credentials — set via environment or source a .env file:
#   export BKG_USER=... BKG_PASS=...
# Never commit real credentials to version control.
BKG_USER="${BKG_USER:-}"
BKG_PASS="${BKG_PASS:-}"
# Optional smartphone reachability check (set via env if used)
PHONE_IP="${PHONE_IP:-}"
PHONE_USER="${PHONE_USER:-}"
PHONE_SSH_PORT="${PHONE_SSH_PORT:-8022}"
# Base station IP (for user-facing hints in fail messages)
BASE_HOST="${BASE_HOST:-<base-station-ip>}"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --watch) WATCH=true; shift ;;
        --json)  JSON=true; shift ;;
        -h|--help)
            echo "Verwendung: $0 [--watch] [--json]"
            exit 0 ;;
        *) shift ;;
    esac
done

# Farben
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

PASS=0
FAIL=0
WARN=0
RESULTS=()
JSON_ITEMS=()

ok()   { PASS=$((PASS+1)); RESULTS+=("${GREEN}  OK${NC}   $1"); JSON_ITEMS+=("{\"status\":\"ok\",\"component\":\"$1\"}"); }
fail() { FAIL=$((FAIL+1)); RESULTS+=("${RED}  FAIL${NC} $1 ${RED}-> $2${NC}"); JSON_ITEMS+=("{\"status\":\"fail\",\"component\":\"$1\",\"fix\":\"$2\"}"); }
warn() { WARN=$((WARN+1)); RESULTS+=("${YELLOW}  WARN${NC} $1 ${YELLOW}-> $2${NC}"); JSON_ITEMS+=("{\"status\":\"warn\",\"component\":\"$1\",\"hint\":\"$2\"}"); }

run_checks() {
    PASS=0; FAIL=0; WARN=0; RESULTS=(); JSON_ITEMS=()

    #===================================================================
    # 1. HARDWARE
    #===================================================================
    echo -e "${BLUE}[1/8] Hardware${NC}"

    # C2-M2X USB
    if [[ -e /dev/c2m2x ]]; then
        ACTUAL=$(readlink -f /dev/c2m2x)
        ok "C2-M2X USB ($ACTUAL)"
    else
        if lsusb 2>/dev/null | grep -q "1a86:55d2"; then
            fail "C2-M2X USB erkannt aber /dev/c2m2x fehlt" "udev: sudo udevadm control --reload-rules && sudo udevadm trigger"
        else
            fail "C2-M2X USB nicht verbunden" "USB-Kabel pruefen, Board einschalten"
        fi
    fi

    # C2-M2X Port 2
    if [[ -e /dev/c2m2x_port2 ]]; then
        ok "C2-M2X Port 2 ($(readlink -f /dev/c2m2x_port2))"
    else
        [[ -e /dev/c2m2x ]] && fail "C2-M2X Port 2 fehlt" "udev-Regeln pruefen: /etc/udev/rules.d/99-gnss.rules"
    fi

    # C2-M2X antwortet
    if [[ -e /dev/c2m2x_port2 ]]; then
        RESPONSE=$(echo "LOG VERSION ONCE" | timeout 3 socat - "$C2M2X_CMD",rawer 2>/dev/null | strings | head -1)
        if [[ -n "$RESPONSE" ]]; then
            ok "C2-M2X antwortet"
        else
            fail "C2-M2X antwortet nicht" "Baudrate pruefen (115200), oder anderer COM-Port? Ports evtl. vertauscht"
        fi
    fi

    #===================================================================
    # 2. C2-M2X KONFIGURATION
    #===================================================================
    echo -e "${BLUE}[2/8] C2-M2X Konfiguration${NC}"

    if [[ -e "$C2M2X_CMD" ]]; then
        CONFIG=$({
            echo "RTKTYPE"
            sleep 1
            echo "WORKFREQS"
            sleep 2
        } | socat - "$C2M2X_CMD",rawer 2>/dev/null | strings)

        # Basis-Modus
        if echo "$CONFIG" | grep -q "RTKTYPE BASE"; then
            ok "RTKTYPE BASE"
        else
            fail "RTKTYPE nicht BASE" "Sende: RTKTYPE BASE && SAVECONFIG"
        fi

        # Konstellationen
        if echo "$CONFIG" | grep -q "NAVSYS.*GPS.*GLONASS.*GALILEO.*BEIDOU"; then
            ok "Alle Konstellationen aktiv (GPS/GLO/GAL/BDS)"
        elif echo "$CONFIG" | grep -q "GPS"; then
            warn "Nicht alle Konstellationen aktiv" "Sende: WORKFREQS pruefen"
        else
            warn "Konstellations-Status unklar" "WORKFREQS manuell pruefen"
        fi
    fi

    #===================================================================
    # 3. SATELLITENEMPFANG
    #===================================================================
    echo -e "${BLUE}[3/8] Satellitenempfang${NC}"

    if [[ -e "$C2M2X_CMD" ]]; then
        BESTPOS=$({
            echo "LOG BESTPOSA ONCE"
            sleep 3
        } | socat - "$C2M2X_CMD",rawer 2>/dev/null | strings | grep "BESTPOSA" | head -1)

        if [[ -n "$BESTPOS" ]]; then
            STATUS=$(echo "$BESTPOS" | sed 's/.*784;//' | cut -d',' -f1)
            SATS=$(echo "$BESTPOS" | grep -oP '\d+,\d+,\d+,\d+,\d\d,\d\d,\d+,\d+\*' | cut -d',' -f1 || echo "0")
            WEEK=$(echo "$BESTPOS" | grep -oP ',2\d\d\d,' | tr -d ',' || echo "?")

            if [[ "$STATUS" == "SOL_COMPUTED" ]] || [[ "$STATUS" == "SINGLE" ]] || [[ "$STATUS" == "NARROW_INT" ]]; then
                ok "Position: $STATUS ($SATS Satelliten)"
            elif [[ "${SATS:-0}" -ge 4 ]]; then
                ok "Tracking: $SATS Satelliten (Status: $STATUS)"
            elif [[ "${SATS:-0}" -ge 1 ]]; then
                warn "Nur $SATS Satellit(en) (min. 4 fuer Fix)" "Antenne mit besserem Himmelsblick positionieren"
            else
                fail "0 Satelliten" "Antenne pruefen: Koaxkabel fest? Himmelsblick? Antennenspeisung?"
            fi

            # GPS-Woche
            if [[ "$WEEK" == "1356" ]] || [[ -z "$WEEK" ]]; then
                warn "GPS-Woche $WEEK (Kaltstart)" "A-GPS einspeisen oder warten (5-15 Min)"
            else
                ok "GPS-Woche $WEEK (korrekt)"
            fi
        else
            fail "Keine BESTPOSA Antwort" "C2-M2X Konfiguration pruefen: LOG COM3 BESTPOSA ONTIME 1"
        fi
    fi

    #===================================================================
    # 4. RTCM-AUSGABE
    #===================================================================
    echo -e "${BLUE}[4/8] RTCM-Ausgabe${NC}"

    if [[ -e /dev/c2m2x ]]; then
        # Prüfe ob auf COM1 RTCM-Daten kommen
        RTCM_DEV=$(readlink -f /dev/c2m2x)
        # Kann nicht direkt lesen wenn Caster das Device hält
        # Prüfe über Caster-Log
        if systemctl is-active --quiet gnss-caster 2>/dev/null; then
            BPS=$(sudo journalctl -u gnss-caster --since "10s ago" --no-pager 2>/dev/null | tail -1 | grep -oP '\d+ bps' | head -1)
            if [[ -n "$BPS" ]]; then
                BPS_NUM=$(echo "$BPS" | grep -oP '\d+')
                if [[ "$BPS_NUM" -gt 100 ]]; then
                    ok "RTCM-Stream: $BPS"
                elif [[ "$BPS_NUM" -gt 0 ]]; then
                    warn "RTCM-Stream schwach: $BPS" "Wenige Satelliten, Antenne verbessern"
                else
                    fail "RTCM-Stream: 0 bps" "C2-M2X hat keinen Satellitenempfang oder RTCM nicht konfiguriert"
                fi
            fi
        else
            warn "Caster nicht aktiv, kann RTCM nicht pruefen" "sudo systemctl start gnss-caster"
        fi
    fi

    #===================================================================
    # 5. NTRIP-CASTER
    #===================================================================
    echo -e "${BLUE}[5/8] NTRIP-Caster (str2str)${NC}"

    # Service-Status
    if systemctl is-active --quiet gnss-caster 2>/dev/null; then
        ok "gnss-caster Service aktiv"
    else
        fail "gnss-caster Service nicht aktiv" "sudo systemctl start gnss-caster"
    fi

    # Port offen
    if ss -tlnp 2>/dev/null | grep -q ":${NTRIP_PORT}"; then
        ok "Port $NTRIP_PORT lauscht"
    else
        fail "Port $NTRIP_PORT nicht offen" "Caster laeuft nicht oder falscher Port"
    fi

    # Source Table
    SRCTABLE=$(curl --http0.9 -s --max-time 3 "http://localhost:${NTRIP_PORT}/" 2>/dev/null)
    if echo "$SRCTABLE" | grep -q "SOURCETABLE"; then
        MOUNTS=$(echo "$SRCTABLE" | grep "^STR;" | cut -d';' -f2 | tr '\n' ', ')
        ok "Source Table: Mount-Points: ${MOUNTS:-keine}"
    else
        fail "Source Table nicht abrufbar" "Caster-Konfiguration pruefen"
    fi

    # Client verbunden?
    LAST_LOG=$(sudo journalctl -u gnss-caster --since "10s ago" --no-pager 2>/dev/null | tail -1)
    if echo "$LAST_LOG" | grep -q "waiting\.\.\."; then
        warn "Kein NTRIP-Client verbunden" "Smartphone NTRIP App: Host $BASE_HOST, Port 2101, Mount BASE1"
    else
        CLIENT_IP=$(echo "$LAST_LOG" | grep -oP '\d+\.\d+\.\d+\.\d+' | tail -1)
        if [[ -n "$CLIENT_IP" ]]; then
            ok "Client verbunden: $CLIENT_IP"
        fi
    fi

    #===================================================================
    # 6. NETZWERK
    #===================================================================
    echo -e "${BLUE}[6/8] Netzwerk${NC}"

    # WLAN
    WLAN_IP=$(ip addr show wlp0s20f3 2>/dev/null | grep -oP 'inet \K[\d.]+')
    if [[ -n "$WLAN_IP" ]]; then
        SSID=$(nmcli -t -f active,ssid dev wifi 2>/dev/null | grep "^yes:" | cut -d: -f2)
        ok "WLAN: $WLAN_IP (SSID: ${SSID:-?})"
    else
        fail "WLAN nicht verbunden" "sudo nmcli device wifi connect <SSID> password <KEY>"
    fi

    # Internet / DNS
    if timeout 3 ping -c1 8.8.8.8 &>/dev/null; then
        ok "Internet erreichbar"
    else
        warn "Kein Internet" "Fuer BKG A-GPS und Updates benoetigt, lokal nicht zwingend"
    fi

    # Firewall Port 2101
    # Teste von aussen (kann nicht von localhost testen)
    if timeout 3 bash -c "echo > /dev/tcp/localhost/${NTRIP_PORT}" 2>/dev/null; then
        ok "Port $NTRIP_PORT lokal erreichbar"
    fi

    #===================================================================
    # 7. SMARTPHONE (optional)
    #===================================================================
    echo -e "${BLUE}[7/8] Smartphone (${PHONE_IP:-not configured})${NC}"

    if [[ -z "$PHONE_IP" || -z "$PHONE_USER" ]]; then
        warn "Smartphone-Check uebersprungen" "PHONE_IP und PHONE_USER als ENV setzen"
    elif timeout 3 bash -c "echo > /dev/tcp/${PHONE_IP}/${PHONE_SSH_PORT}" 2>/dev/null; then
        ok "Smartphone SSH erreichbar ($PHONE_IP:$PHONE_SSH_PORT)"

        # Teste ob Phone den Caster erreichen kann
        PHONE_TEST=$(timeout 8 ssh -o StrictHostKeyChecking=no -o ConnectTimeout=3 -o BatchMode=yes -p "$PHONE_SSH_PORT" "${PHONE_USER}@${PHONE_IP}" \
            "timeout 3 curl --http0.9 -s --max-time 3 http://${BASE_HOST}:${NTRIP_PORT}/ 2>/dev/null | head -1 | grep -q SOURCETABLE && echo OK || echo FAIL" 2>/dev/null || echo "TIMEOUT")
        if [[ "$PHONE_TEST" == "OK" ]]; then
            ok "Phone -> Caster Port $NTRIP_PORT erreichbar"
        else
            fail "Phone kann Caster nicht erreichen" "Firewall? IP geaendert? Phone WLAN pruefen"
        fi
    else
        warn "Smartphone nicht erreichbar via SSH" "Phone im gleichen WLAN? Termux SSHD aktiv?"
    fi

    #===================================================================
    # 8. EXTERNE DIENSTE
    #===================================================================
    echo -e "${BLUE}[8/8] Externe Dienste${NC}"

    # BKG NTRIP
    if timeout 5 bash -c "echo > /dev/tcp/${BKG_HOST}/${BKG_PORT}" 2>/dev/null; then
        ok "BKG Caster erreichbar ($BKG_HOST:$BKG_PORT)"

        if [[ -z "$BKG_USER" || -z "$BKG_PASS" ]]; then
            warn "BKG Credentials nicht gesetzt" "BKG_USER/BKG_PASS als ENV exportieren"
        else
        # Teste Login
        timeout 8 str2str \
            -in "ntrip://${BKG_USER}:${BKG_PASS}@${BKG_HOST}:${BKG_PORT}/BCEP00BKG0" \
            -out "file:///tmp/bkg_status_test.bin" \
            -t 0 2>/dev/null &
        sleep 5
        kill %1 2>/dev/null; wait 2>/dev/null
        BKG_TEST=$(stat -c%s /tmp/bkg_status_test.bin 2>/dev/null || echo 0)
        rm -f /tmp/bkg_status_test.bin

        if [[ "$BKG_TEST" -gt 100 ]]; then
            ok "BKG Login + A-GPS Stream ($BKG_TEST Bytes)"
        elif [[ "$BKG_TEST" -gt 0 ]]; then
            warn "BKG Stream schwach ($BKG_TEST Bytes)" "Verbindung instabil"
        else
            fail "BKG Login fehlgeschlagen" "Account abgelaufen? Credentials pruefen"
        fi
        fi
    else
        warn "BKG Caster nicht erreichbar" "Internet-Verbindung pruefen"
    fi

    # RTK2go (Backup)
    if timeout 3 bash -c "echo > /dev/tcp/rtk2go.com/2101" 2>/dev/null; then
        ok "RTK2go erreichbar (Backup A-GPS)"
    else
        warn "RTK2go nicht erreichbar" "Nur Backup, nicht kritisch"
    fi

    #===================================================================
    # ZUSAMMENFASSUNG
    #===================================================================
    echo ""
    echo "=========================================="
    echo -e " ${BLUE}GNSS/RTK Status-Zusammenfassung${NC}"
    echo " $(date '+%Y-%m-%d %H:%M:%S')"
    echo "=========================================="
    echo ""
    for r in "${RESULTS[@]}"; do
        echo -e "$r"
    done
    echo ""
    echo -e "  ${GREEN}OK: $PASS${NC}  ${RED}FAIL: $FAIL${NC}  ${YELLOW}WARN: $WARN${NC}"

    if [[ $FAIL -gt 0 ]]; then
        echo ""
        echo -e "  ${RED}Es gibt $FAIL Fehler die behoben werden sollten.${NC}"
        return 1
    elif [[ $WARN -gt 0 ]]; then
        echo ""
        echo -e "  ${YELLOW}$WARN Warnungen - System eingeschraenkt funktionsfaehig.${NC}"
        return 0
    else
        echo ""
        echo -e "  ${GREEN}Alle Systeme betriebsbereit.${NC}"
        return 0
    fi
}

#===================================================================
# JSON-Ausgabe
#===================================================================
if [[ "$JSON" == true ]]; then
    run_checks > /dev/null 2>&1 || true
    echo "["
    for i in "${!JSON_ITEMS[@]}"; do
        if [[ $i -lt $((${#JSON_ITEMS[@]}-1)) ]]; then
            echo "  ${JSON_ITEMS[$i]},"
        else
            echo "  ${JSON_ITEMS[$i]}"
        fi
    done
    echo "]"
    exit 0
fi

#===================================================================
# Watch-Modus
#===================================================================
if [[ "$WATCH" == true ]]; then
    while true; do
        clear
        run_checks || true
        echo ""
        echo "(Aktualisierung alle 30s, Ctrl+C zum Beenden)"
        sleep 30
    done
else
    run_checks
fi
