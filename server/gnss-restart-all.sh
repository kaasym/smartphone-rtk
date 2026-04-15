#!/bin/bash
# GNSS Services - Complete Restart
# Usage: gnss-restart-all.sh
echo "[INFO] Stopping all GNSS services..."
systemctl stop gnss-merger gnss-caster gnss-bkg-ephem gnss-proxy
sleep 2
echo "[INFO] Starting services in order..."
systemctl start gnss-proxy
sleep 1
systemctl start gnss-caster gnss-bkg-ephem
sleep 1
systemctl start gnss-merger
sleep 2
echo "[INFO] Service status:"
systemctl is-active gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem
echo ""
echo "[INFO] Checking data flow on port 2102..."
DATA=$(timeout 3 bash -c 'cat < /dev/tcp/127.0.0.1/2102' 2>/dev/null | wc -c)
if [ "$DATA" -gt 0 ]; then
    echo "[OK] RTCM data flowing (${DATA} bytes in 3s)"
else
    echo "[WARN] No data on port 2102 yet — may need a few more seconds"
fi
