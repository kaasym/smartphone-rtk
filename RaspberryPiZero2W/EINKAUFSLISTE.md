# Einkaufsliste: GNSS-Basisstation auf Raspberry Pi Zero 2 W

Stand: 2026-04-09

## Pflicht (ohne geht es nicht)

| # | Artikel | Spezifikation | ca. Preis | Anmerkung |
|---|---------|---------------|-----------|-----------|
| 1 | **Raspberry Pi Zero 2 W** | BCM2710A1, 512 MB, WiFi 2.4 GHz | 18-22 EUR | Quad-Core ARM Cortex-A53 @ 1 GHz |
| 2 | **microSD-Karte** | 16-32 GB, Class 10 / A1, z.B. SanDisk Ultra | 6-10 EUR | Raspberry Pi OS Lite (headless) |
| 3 | **USB-Netzteil fuer Pi** | 5V / 2.5A, Micro-USB Stecker | 8-12 EUR | Offizielles RPi-Netzteil empfohlen |
| 4 | **Powered USB Hub** | 4+ Ports, eigenes Netzteil (5V/2-3A) | 12-20 EUR | MUSS extern versorgt sein! Pi OTG liefert nur ~100 mA |
| 5 | **USB OTG Adapter** | Micro-USB Male → USB-A Female | 3-5 EUR | Verbindet Pi Zero Data-Port mit USB Hub |
| 6 | **USB-A auf USB-A Kabel** | Kurz (20-30 cm) | 3-5 EUR | Hub → ByNav C2-M2X (pruefen ob ByNav Micro-USB hat) |

## Optional (empfohlen)

| # | Artikel | Spezifikation | ca. Preis | Anmerkung |
|---|---------|---------------|-----------|-----------|
| 7 | **Gehaeuse fuer Pi Zero 2 W** | mit GPIO-Zugang, z.B. Flirc oder offizielles RPi | 5-10 EUR | Schutz + passive Kuehlung |
| 8 | **GPIO Header** | 2x20 Pin, zum Loeten | 2 EUR | Falls Pi ohne vorgeloeteten Header kommt |
| 9 | **Kuehlkoerper** | Selbstklebend, fuer BCM2710A1 | 2-3 EUR | Empfohlen bei 24/7 Dauerbetrieb |
| 10 | **USB-Ethernet-Adapter** | USB 2.0, 100 Mbit | 8-12 EUR | Falls WLAN nicht zuverlaessig genug (ueber Hub) |

## Fuer Ersteinrichtung (einmalig, danach headless via SSH)

| # | Artikel | Spezifikation | ca. Preis | Anmerkung |
|---|---------|---------------|-----------|-----------|
| 11 | **Mini-HDMI auf HDMI Adapter** | Mini-HDMI Male → HDMI Female | 5-8 EUR | Fuer initiale Einrichtung mit Monitor |
| 12 | **USB-Tastatur** | Beliebig (ueber USB Hub) | vorhanden? | Nur fuer Ersteinrichtung |

## Bereits vorhanden (nicht bestellen)

- ByNav C2-M2X Empfaenger + USB-Kabel
- ArduSimple Calibrated Survey Quadband Antenne + Koaxkabel
- u-blox MAX-F10S / MIKROE Click Logger (optional, nur fuer NTP)
- ByNav BY403 Antenne (am MAX-F10S)
- FritzBox mit WireGuard VPN (Fernzugriff)
- BKG NTRIP Account (eigener Username, beim BKG zu beantragen)

---

## Geschaetzte Gesamtkosten

| Kategorie | Kosten |
|-----------|--------|
| Pflicht (Pos. 1-6) | **50-74 EUR** |
| Optional (Pos. 7-10) | 17-27 EUR |
| Ersteinrichtung (Pos. 11-12) | 5-8 EUR |
| **Gesamt (alles)** | **72-109 EUR** |

## Bezugsquellen

- **Raspberry Pi Zero 2 W:** berrybase.de, buyzero.de, reichelt.de, amazon.de
- **Zubehoer:** amazon.de, reichelt.de, pollin.de
- **TIPP:** Viele Shops bieten Pi Zero 2 W Starter-Kits an (Pi + Gehaeuse + Netzteil + SD + OTG-Adapter, ~35-45 EUR)

## Wichtige Hinweise vor Bestellung

1. **Pi Zero 2 W** hat Micro-USB (nicht USB-C wie neuere Pi-Modelle)
2. **Zwei Micro-USB Ports:** Links = Power, Rechts = Data (OTG)
3. **Kein Ethernet:** Nur WiFi 2.4 GHz (5 GHz nicht unterstuetzt)
4. **RAM nicht erweiterbar:** 512 MB fest — reicht fuer unsere Services (30-50 MB Verbrauch)
5. **SD-Karte:** Qualitaet wichtig fuer 24/7! Billige Karten versagen nach Monaten
