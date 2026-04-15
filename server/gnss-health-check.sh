#!/bin/bash
# GNSS Services Health Check — runs every 5 minutes via cron
# Checks if port 2102 delivers data. If not, restarts all services.
TIMEOUT=5
DATA=$(timeout $TIMEOUT bash -c 'cat < /dev/tcp/127.0.0.1/2102' 2>/dev/null | wc -c)
if [ "$DATA" -lt 10 ]; then
    echo "$(date): HEALTH CHECK FAILED — no data on port 2102 (${DATA} bytes). Restarting services." >> /var/log/gnss/health-check.log
    systemctl restart gnss-proxy gnss-caster gnss-merger gnss-bkg-ephem
else
    echo "$(date): OK (${DATA} bytes in ${TIMEOUT}s)" >> /var/log/gnss/health-check.log
fi
