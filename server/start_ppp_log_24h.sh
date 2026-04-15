#!/bin/bash
# PPP Raw Logging - 24 Stunden
LOGFILE=/home/user/ppp_log_20260401_0618.bin
STATUSLOG=/home/user/ppp_log_status_24h.txt
DURATION=86400  # 24h in Sekunden
PORT=/dev/ttyACM3

echo "Starting 24h PPP raw logging to $LOGFILE" | tee $STATUSLOG
echo "Duration: 24 hours" | tee -a $STATUSLOG
echo "Start: $(date -u)" | tee -a $STATUSLOG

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

# Receiver info alle 5 min
sudo bash -c "printf 'LOG COM3 RXSTATUSB ONTIME 300\r\n' > $PORT"
sleep 1

echo "Logs aktiviert. Starte Aufzeichnung fuer 24h..." | tee -a $STATUSLOG

# Daten aufzeichnen
sudo timeout $DURATION cat $PORT > $LOGFILE

# Nach 24h: Logs wieder stoppen
sudo bash -c "printf 'UNLOGALL COM3\r\n' > $PORT"

echo "" | tee -a $STATUSLOG
echo "Logging beendet: $(date -u)" | tee -a $STATUSLOG
echo "Datei: $LOGFILE" | tee -a $STATUSLOG
ls -lh $LOGFILE | tee -a $STATUSLOG
