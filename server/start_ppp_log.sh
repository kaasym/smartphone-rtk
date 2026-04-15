#!/bin/bash
# PPP Raw Logging - 7 Stunden
LOGFILE=/home/user/ppp_log_20260331_1323.bin
DURATION=25200  # 7h in Sekunden
PORT=/dev/ttyACM3

echo "Starting PPP raw logging to $LOGFILE"
echo "Duration: 7 hours (until 20:23 UTC)"
echo "Start: Tue Mar 31 13:23:05     2026"

# Serial port konfigurieren
sudo stty -F $PORT 115200 raw -echo

# Erst alte Logs auf COM3 stoppen
sudo bash -c "printf 'UNLOGALL COM3\r\n' > $PORT"
sleep 2

# Raw-Observations alle 1 Sekunde
sudo bash -c "printf 'LOG COM3 RANGECMPB ONTIME 1\r\n' > $PORT"
sleep 1

# Ephemeriden
sudo bash -c "printf 'LOG COM3 RAWEPHEMB ONTIME 30\r\n' > $PORT"
sleep 1
sudo bash -c "printf 'LOG COM3 GLOEPHEMERISB ONTIME 30\r\n' > $PORT"
sleep 1
sudo bash -c "printf 'LOG COM3 GALEPHEMERISB ONTIME 30\r\n' > $PORT"
sleep 1
sudo bash -c "printf 'LOG COM3 BDSEPHEMERISB ONTIME 30\r\n' > $PORT"
sleep 1

# Receiver info (einmalig + alle 5 min)
sudo bash -c "printf 'LOG COM3 RXSTATUSB ONTIME 300\r\n' > $PORT"
sleep 1

echo "Logs aktiviert. Starte Aufzeichnung fuer $DURATION Sekunden..."

# Daten aufzeichnen
sudo timeout $DURATION cat $PORT > $LOGFILE

# Nach 7h: Logs wieder stoppen
sudo bash -c "printf 'UNLOGALL COM3\r\n' > $PORT"

echo ""
echo "Logging beendet: Tue Mar 31 13:23:05     2026"
echo "Datei: $LOGFILE"
ls -lh $LOGFILE
