#!/bin/bash
#===============================================================================
# run_ppp.sh — Lokale PPP-Verarbeitung mit RTKLIB
# Fuer 24h-Log vom 01-02.04.2026
# Ausfuehren: nach Log-Ende + 1-2 Tage (Precise Products Latenz)
#===============================================================================
set -euo pipefail

WORKDIR=/home/user/ppp_work
LOGBIN=/home/user/ppp_log_20260401_0618.bin
ANTEX=/home/user/ppp_combined.atx
CONVBIN=/usr/local/bin/convbin
RNX2RTKP=/usr/local/bin/rnx2rtkp

mkdir -p "$WORKDIR"
cd "$WORKDIR"

echo '============================================='
echo ' GNSS PPP Processing — 24h Log 2026-04-01'
echo '============================================='
echo ''

#--- Schritt 1: RINEX konvertieren ---
echo '[1/5] Konvertiere Binary -> RINEX...'
if [ ! -f obs.obs ]; then
    $CONVBIN "$LOGBIN" \
        -r nov \
        -v 3.04 \
        -o obs.obs \
        -n nav.nav \
        -hant 'AS-ANT3BCAL01' 'NONE' \
        -ha 0/0/0 \
        -od -os -oi -ot
    echo "  OBS: $(wc -l < obs.obs) Zeilen"
    echo "  NAV: $(wc -l < nav.nav) Zeilen"
else
    echo '  RINEX bereits vorhanden, ueberspringe.'
fi

#--- Schritt 2: Precise Products herunterladen ---
echo ''
echo '[2/5] Lade Precise Products von CODE...'
CODE_URL='http://ftp.aiub.unibe.ch/CODE'

# GPS-Week 2412, DoW 3+4
for DOW in 3 4; do
    for SUFFIX in EPH_R CLK_R ERP_R; do
        FILE="COD2412${DOW}.${SUFFIX}"
        if [ ! -f "$FILE" ]; then
            echo "  Downloading $FILE..."
            curl -s -f -o "$FILE" "${CODE_URL}/2026/${FILE}" 2>/dev/null || \
            curl -s -f -o "$FILE" "${CODE_URL}/${FILE}" 2>/dev/null || \
            echo "  WARNUNG: $FILE nicht verfuegbar"
        else
            echo "  Vorhanden: $FILE"
        fi
    done
done

# MGEX Multi-GNSS versuchen
CODE_MGEX='http://ftp.aiub.unibe.ch/CODE_MGEX/CODE'
for DOW in 3 4; do
    for SUFFIX in EPH CLK; do
        FILE="COM2412${DOW}.${SUFFIX}.Z"
        UNZIPPED="COM2412${DOW}.${SUFFIX}"
        if [ ! -f "$UNZIPPED" ]; then
            echo "  Downloading MGEX $FILE..."
            if curl -s -f -o "$FILE" "${CODE_MGEX}/2026/${FILE}" 2>/dev/null; then
                gunzip -f "$FILE"
                echo "  OK: $UNZIPPED"
            else
                rm -f "$FILE"
                echo "  WARNUNG: MGEX $FILE nicht verfuegbar"
            fi
        else
            echo "  Vorhanden: $UNZIPPED"
        fi
    done
done

echo ''
echo '  Verfuegbare Produkte:'
ls -lh COD2412* COM2412* 2>/dev/null || echo '  KEINE Produkte gefunden!'

#--- Schritt 3: Pruefen ---
echo ''
echo '[3/5] Pruefe Voraussetzungen...'
MISSING=0
for F in obs.obs nav.nav; do
    if [ -f "$F" ]; then
        echo "  OK: $F"
    else
        echo "  FEHLT: $F"
        MISSING=1
    fi
done

if [ -f "$ANTEX" ]; then
    echo "  OK: ANTEX"
else
    echo "  FEHLT: ANTEX"
    MISSING=1
fi

# Mindestens ein SP3+CLK Paar finden
SP3_FILES=""
CLK_FILES=""
ERP_FILE=""

# Bevorzuge MGEX, Fallback GPS-only
for DOW in 3 4; do
    if [ -f "COM2412${DOW}.EPH" ]; then
        SP3_FILES="$SP3_FILES COM2412${DOW}.EPH"
    elif [ -f "COD2412${DOW}.EPH_R" ]; then
        SP3_FILES="$SP3_FILES COD2412${DOW}.EPH_R"
    fi
    if [ -f "COM2412${DOW}.CLK" ]; then
        CLK_FILES="$CLK_FILES COM2412${DOW}.CLK"
    elif [ -f "COD2412${DOW}.CLK_R" ]; then
        CLK_FILES="$CLK_FILES COD2412${DOW}.CLK_R"
    fi
    if [ -f "COD2412${DOW}.ERP_R" ]; then
        ERP_FILE="COD2412${DOW}.ERP_R"
    fi
done

SP3_FILES=$(echo $SP3_FILES | xargs)
CLK_FILES=$(echo $CLK_FILES | xargs)

if [ -z "$SP3_FILES" ]; then
    echo "  FEHLT: SP3 Orbits"
    MISSING=1
else
    echo "  OK: SP3 = $SP3_FILES"
fi

if [ -z "$CLK_FILES" ]; then
    echo "  FEHLT: CLK Clocks"
    MISSING=1
else
    echo "  OK: CLK = $CLK_FILES"
fi

if [ $MISSING -eq 1 ]; then
    echo ''
    echo '  ABBRUCH: Nicht alle Dateien vorhanden.'
    echo '  Precise Products brauchen 1-2 Tage Latenz.'
    echo '  Dieses Script spaeter erneut ausfuehren.'
    exit 1
fi

#--- Schritt 4: Config erstellen ---
echo ''
echo '[4/5] Erstelle PPP-Konfiguration...'

# navsys: 1=GPS, 5=GPS+GLO, 13=GPS+GLO+GAL, 45=GPS+GLO+GAL+BDS
NAVSYS=1
if echo "$SP3_FILES" | grep -q COM; then
    NAVSYS=45
    echo "  MGEX Produkte -> Multi-GNSS (GPS+GLO+GAL+BDS)"
else
    echo "  GPS-only Produkte -> nur GPS"
fi

cat > ppp_static.conf << CONF
# PPP Static — RTKLIB Config
# 24h Log, ArduSimple Calibrated, ByNav C2-M2X

# Processing Mode
pos1-posmode    = ppp-static
pos1-frequency  = l1+l2
pos1-soltype    = combined
pos1-elmask     = 15
pos1-dynamics   = off
pos1-tidecorr   = off
pos1-ionoopt    = dual-freq
pos1-tropopt    = est-ztdgrad
pos1-sateph     = precise
pos1-posopt1    = on
pos1-posopt2    = on
pos1-posopt3    = on
pos1-posopt4    = off
pos1-posopt5    = off
pos1-navsys     = $NAVSYS

# Ambiguity Resolution
pos2-armode     = off
pos2-slipthres  = 0.05
pos2-rejionno   = 30
pos2-niter      = 1

# Output
out-solformat   = llh
out-outhead     = on
out-outopt      = on
out-timesys     = gpst
out-timeform    = hms
out-timendec    = 3
out-degform     = deg
out-height      = ellipsoidal
out-solstatic   = all
out-outstat     = residual

# Statistics
stats-eratio1   = 300
stats-eratio2   = 300
stats-errphase  = 0.003
stats-errphaseel= 0.003
stats-errdoppler= 1
stats-stdbias   = 30
stats-stdiono   = 0.03
stats-stdtrop   = 0.3
stats-prnbias   = 1e-04
stats-prniono   = 1e-03
stats-prntrop   = 1e-04
stats-clkstab   = 5e-12

# Antenna — ArduSimple Calibrated Survey Quadband
ant1-postype    = rinexhead
ant1-anttype    = AS-ANT3BCAL01   NONE
ant1-antdele    = 0
ant1-antdeln    = 0
ant1-antdelu    = 0

# Files
file-satantfile = $ANTEX
file-rcvantfile = $ANTEX
CONF

if [ -n "$ERP_FILE" ]; then
    echo "file-eopfile    = $WORKDIR/$ERP_FILE" >> ppp_static.conf
fi

echo '  Config geschrieben: ppp_static.conf'

#--- Schritt 5: PPP ausfuehren ---
echo ''
echo '[5/5] Starte PPP-Verarbeitung...'
echo "  SP3: $SP3_FILES"
echo "  CLK: $CLK_FILES"
echo "  ANTEX: $ANTEX"
echo "  navsys: $NAVSYS"
echo ''

$RNX2RTKP -k ppp_static.conf \
    -o ppp_result.pos \
    -ti 30 \
    obs.obs \
    nav.nav \
    $SP3_FILES \
    $CLK_FILES

echo ''
echo '============================================='
echo ' PPP-Verarbeitung abgeschlossen!'
echo '============================================='
echo ''
echo 'Ergebnis: ppp_result.pos'
ls -lh ppp_result.pos
echo ''

# Zusammenfassung: letzte 10 konvergierte Epochen
echo 'Letzte 10 Epochen:'
grep -v '^%' ppp_result.pos | tail -10
echo ''
echo 'Vergleich mit externer PPP-Referenzposition (falls vorhanden):'
echo '  Referenz: <LAT> <LON> <HEIGHT>'
