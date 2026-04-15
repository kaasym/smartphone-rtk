# Third-Party Licenses

Dieses Repository enthält oder verlinkt die folgenden Komponenten von
Drittanbietern. Die jeweiligen Lizenzen bleiben gültig.

---

## RTKLIB (eingebettet)

- **Verzeichnis:** `rtklib-source/`, `GnssRtkApp/rtklib/src/main/cpp/rtklib/`
- **Original-Autor:** T. Takasu
- **Verwendeter Fork:** rtklibexplorer / RTKLIB, `demo5`-Branch
  (<https://github.com/rtklibexplorer/RTKLIB>)
- **Lizenz:** BSD 2-Clause License

```
Copyright (c) 2007-, T. Takasu, All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

- Redistributions of source code must retain the above copyright
  notice, this list of conditions and the following disclaimer.
- Redistributions in binary form must reproduce the above copyright
  notice, this list of conditions and the following disclaimer in the
  documentation and/or other materials provided with the distribution.
- The software package includes some companion executive binaries or
  shared libraries necessary to execute APs on Windows. These licenses
  succeed to the original ones of these software.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE
LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
POSSIBILITY OF SUCH DAMAGE.
```

Die Kombination aus GPL-3-lizenziertem Projekt-Code und BSD-2-lizenziertem
RTKLIB-Code ist zulässig: Die BSD-2-Clause ist GPL-kompatibel. Das
Gesamtwerk darf unter GPL-3 weitergegeben werden; die BSD-2-Bedingungen
müssen für die betroffenen RTKLIB-Dateien erhalten bleiben (dieser
Hinweis erfüllt diese Pflicht).

---

## Android-Abhängigkeiten (über Gradle eingebunden, nicht eingebettet)

Die folgenden Bibliotheken werden zur Build-Zeit von Maven Central /
Google's Maven geladen. Ihre Quellen sind nicht in diesem Repository
enthalten.

| Bibliothek | Lizenz |
|---|---|
| AndroidX (Core, AppCompat, Lifecycle, Navigation, Room) | Apache License 2.0 |
| Jetpack Compose (UI, Material3) | Apache License 2.0 |
| Hilt (Dependency Injection) | Apache License 2.0 |
| Kotlin Coroutines | Apache License 2.0 |
| OkHttp (HTTP-Client für NTRIP-Sourcetable) | Apache License 2.0 |

Details zu den exakten Versionen finden sich in den `build.gradle.kts`-Dateien.

---

## Weitere genutzte Dienste und Datenquellen

- **BKG (Bundesamt für Kartographie und Geodäsie)** — NTRIP-Broadcast-Caster
  `products.igs-ip.net` für Ephemeriden-Streams (separater Account
  erforderlich, Nutzungsbedingungen des BKG).
- **IGS / NGS (International GNSS Service / National Geodetic Survey)** —
  freie ANTEX-Dateien (`igs20.atx`, `ngs20.atx`) für
  Antennen-Phasenzentrumskalibrierungen.
- **CSRS-PPP (Natural Resources Canada)** — freier webbasierter
  PPP-Service für statische Basis-Positionsbestimmung.
- **CODE (Center for Orbit Determination in Europe)** — Precise-Ephemeris-
  und Clock-Produkte (MGEX) für PPP-Verarbeitung.

Diese Dienste sind nicht Teil dieses Repositories; ihre jeweiligen
Nutzungsbedingungen gelten unabhängig.
