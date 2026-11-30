# Catalogo delle fonti

> Spostato da `CLAUDE.md` (Sez. 3.2) per tenere leggero il contesto di ogni sessione. Contenuto invariato.

### 3.2 Catalogo (flag di accesso)

API = endpoint machine-to-machine. BROWSER = accessibile via navigazione. RISERVATO = credenziali professionali non delegabili: se mancano, si attiva il fallback.

**A. Civile, societario, commerciale (F.R.I.D.A.Y.)** — Normattiva (API) · Cassazione sez. civili (BROWSER) · Corte Costituzionale Open Data (API) · CURIA/CGUE (API) · Consiglio Nazionale del Notariato (BROWSER) · Registro Imprese/InfoCamere (BROWSER/API) · CONSOB (BROWSER) · Banca d'Italia (BROWSER) · Assonime (RISERVATO) · De Jure / One Legale (RISERVATO).

**B. Penale e procedura penale (F.R.I.D.A.Y.)** — Normattiva (API) · Cassazione sez. penali (BROWSER) · Corte Costituzionale (API) · ItalgiureWeb (RISERVATO) · De Jure / One Legale (RISERVATO) · Diritto.it (BROWSER) · Il Sole 24 Ore Diritto (BROWSER, paywall parziale) · La Tribuna (BROWSER, paywall) · Il Sistema del Diritto Penale (BROWSER) · CED Cassazione (RISERVATO).

**C. Tributario (E.D.I.T.H.)** — Agenzia delle Entrate (BROWSER) · Normattiva (API) · Dipartimento Giustizia Tributaria (BROWSER) · Cassazione sez. tributaria (BROWSER) · CURIA (API) · EUR-Lex (API) · OCSE Modello e Commentario (BROWSER) · IBFD (RISERVATO) · Commercialista Telematico / Fisco e Tasse (BROWSER, community) · Bloomberg Tax / Thomson Reuters (RISERVATO).

**D. Bilancio e principi contabili (K.A.R.E.N.)** — Fondazione OIC (BROWSER) · IFRS Foundation (BROWSER, registrazione gratuita) · Normattiva (API) · CONSOB (BROWSER) · Banca d'Italia (BROWSER) · CNDCEC (BROWSER) · ODCEO Milano (BROWSER) · Commercialista Telematico (BROWSER) · Il Sole 24 Ore Economia (BROWSER) · Aptus.AI (BROWSER).

**E. Giurisprudenza e trasversali (U.L.T.R.O.N.)** — ItalgiureWeb (RISERVATO) · Corte Costituzionale (API) · CURIA (API) · HUDOC/Corte EDU (BROWSER) · Parlamento (BROWSER) · DGT (BROWSER) · De Jure / One Legale (RISERVATO) · Diritto.it (BROWSER) · Il Sole 24 Ore (BROWSER) · DFP (BROWSER).

**F. Fiscalità internazionale (E.D.I.T.H.)** — Legilux (BROWSER) · Chambre de Commerce Luxembourg (BROWSER) · OCSE Tax Database (BROWSER) · IBFD Global Tax Explorer (RISERVATO) · CURIA aiuti di Stato (API) · Ogier / Philippou Law (BROWSER) · Costituzionesocieta.it (BROWSER) · Bloomberg Tax (RISERVATO) · Deloitte International Tax (BROWSER) · Thomson Reuters TRTA (RISERVATO).

**G. Forum e community (solo supporto, mai fonte)** — Fisco e Tasse Forum · Commercialista Telematico Forum · Reddit r/commercialisti · Reddit r/italiapersonalfinance · LinkedIn gruppi · Telegram canali fiscalità · Il Sole 24 Ore Forum · Consiglio Nazionale Forense (istituzionale) · CNDCEC Area Giovani · TaxDome Community.

**H. Banche dati collegate via MCP (le interroga J.A.R.V.I.S. e passa i testi agli specialisti)** — aggiunte il 30/11/2026 dopo prova pratica.

- **Legal Data Hunter** (connettore claude.ai, già collegato; strumenti `mcp__Legal_Data_Hunter__*`). **SECONDA FONTE**, mai unica.
  - Forte su: prassi Agenzia delle Entrate (`IT/AgenziaEntrate`, `IT/AgenziEntrate`: interpelli, circolari, risoluzioni), Cassazione civile dal 2021 (`IT/CassazioneCivile`), Corte costituzionale dal 1956, Consiglio di Stato, Garante privacy, AGCM, Banca d'Italia, ANAC, leggi regionali (anche Sicilia), UE e oltre 230 giurisdizioni (es. Belgio).
  - Debole su: codici e grandi leggi. Prova del 30/11/2026: art. 1341 c.c. e L. 190/2014 **non trovati**. Per le norme si usano Normattiva ed EUR-Lex; "non trovato" su Legal Data Hunter **non** significa "non esiste".
  - Uso: `discover_sources` → `search` (con `country` e `source`) → `get_document`; ogni documento ha l'URL ufficiale da far verificare a U.L.T.R.O.N.
- **TaxCompass** (`https://api.taxcompass.it/mcp`, gratuito, sola lettura, senza chiave; dichiara query non conservate e server in UE). Strumenti: `calculate_italian_tax`, `compare_italian_regimes`, `search_italian_tax_sources`, `list_tax_sources`.
  - Uso: **calcolo deterministico** di imposte e INPS per forfettario 5%/15%, ordinario, impatriati. Ipotesi predefinite da controllare sempre: coefficiente 78% e INPS Gestione Separata 26,07% (non valgono per commercianti e artigiani, né per ogni codice ATECO).
  - È **orientamento, non consulenza** (lo dichiara il servizio stesso): ogni risultato va controllato da E.D.I.T.H. sulle norme vigenti e da U.L.T.R.O.N. sulle fonti, con avvertenza "verificare con professionista abilitato".
