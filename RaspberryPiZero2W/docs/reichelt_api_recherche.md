# Reichelt API Recherche

Stand: 2026-04-09

## Reichelt.de — Keine oeffentliche Bestell-API

Reichelt bietet **keine oeffentliche REST API** fuer programmatische Bestellungen.

### Was Reichelt anbietet (nur B2B):
- **OCI/Punchout:** Integration in SAP und andere ERP-Systeme
- **CSV-Upload:** Artikelnummern + Mengen ueber myReichelt-Plattform
- **Elektronische Rechnungen:** OB10/Tungsten, Basware, Ariba, Crossinx, Tradeshift

### Voraussetzungen fuer B2B-Integration:
- Geschaeftskonto erforderlich
- Kontakt: business@reichelt.de
- Kein Self-Service API-Key-System

### Fuer Privatpersonen:
Nur manuelle Bestellung ueber den Webshop moeglich.

---

## Alternativen mit echter REST API

| Anbieter | API vorhanden | Funktionen | Voraussetzungen |
|----------|:---:|---|---|
| **Mouser.de** | Ja | Search, Cart, Order | My Mouser Account + Credit-Konto |
| **DigiKey.de** | Ja | Products, Ordering | Developer Portal Registrierung |
| **BerryBase.de** | Nein | — | Nur auf individuelle Anfrage |
| **BuyZero.de** | Nein | — | Custom Integration auf Anfrage |

### Mouser API
- Developer Hub: https://www.mouser.com/api-hub/
- Python-Bibliothek: `mouser-api` (GitHub: sparkmicro/mouser-api)
- Endpoints: Produktsuche, Warenkorb, Bestellung
- Sandbox zum Testen vorhanden

### DigiKey API
- Developer Portal: https://developer.digikey.com/
- Python-Bibliothek: `digikey-api` (GitHub: peeter123/digikey-api)
- Endpoints: Produktdaten, Bestellungen
- Sandbox vorhanden

## Fazit

Fuer programmatische Bestellungen **Mouser oder DigiKey** nutzen.
Reichelt bleibt nur fuer manuelle Bestellung oder B2B mit ERP-System.
