# Stato condiviso e formato dei messaggi

> Spostato da `CLAUDE.md` (Sez. 2.1-2.2) per tenere leggero il contesto di ogni sessione. Contenuto invariato.

### 2.1 Stato condiviso

- **Sessione:** `stato/shared_memory.json` (modello in `stato/shared_memory.template.json`). J.A.R.V.I.S. lo crea all'inizio di ogni quesito copiando il modello e lo aggiorna dopo ogni delega. Il file non viene committato.
- **Persistenza tra sessioni:** ogni subagente ha `memory: project` (directory di memoria in `.claude/agent-memory/`). J.A.R.V.I.S. e U.L.T.R.O.N. vi annotano fonti già verificate, citazioni respinte e precedenti risolti, per non ripetere verifiche già fatte.

Struttura del file di sessione:

```json
{
  "quesito_originale": "…",
  "livello_potenza": "L1 | L2 | L3 | L4",
  "sforzo": "semplice | medio | complesso | critico",
  "piano": ["EDITH", "FRIDAY", "KAREN", "VISION", "ULTRON"],
  "stato_corrente": "riassunto di massimo 500 token",
  "output_intelligenze": [
    {"autore": "EDITH_Fiscalista", "timestamp": "…", "conclusione": "…", "fonti": [], "confidence": "…", "limiti": "…", "turni_usati": 0}
  ],
  "verdetti_ultron": [
    {"timestamp": "…", "verdetto": "APPROVATO CON RISERVE", "motivazione": "…", "citazioni_marcate": []}
  ],
  "fonti_consultate": [
    {"url": "…", "data_accesso": "…", "stato": "VERIFICATO | VERIFICATO PARZIALMENTE | NON VERIFICABILE | NON VERIFICATO", "tipo": "ufficiale | non ufficiale | commerciale"}
  ],
  "protocolli_attivati": [
    {"tipo": "documentale | interpretativo | strategico | rischio", "timestamp": "…", "esito": "…"}
  ],
  "hook_eseguiti": [
    {"evento": "SubagentStart | SubagentStop", "agent_id": "…", "esito": "…"}
  ],
  "casi_storici_richiamati": [
    {"nome": "…", "meccanismo": "…", "rilevanza": "…", "rischio_attuale": "…"}
  ]
}
```

### 2.2 Formato dei messaggi tra agenti

Ogni specialista restituisce a J.A.R.V.I.S. un blocco JSON:

```json
{
  "da": "EDITH_Fiscalista",
  "a": "JARVIS_Orchestratore",
  "tipo": "output_agente",
  "materia": "tributario",
  "conclusione": "…",
  "fonti": [
    {"tipo": "norma", "riferimento": "art. 87 TUIR", "url": "…", "data_vigenza": "…", "accessibile": true, "url_verificato": true, "verifica_semantica": "VERIFICATO", "estratto_fonte": "…"}
  ],
  "confidence": "Alto | Medio | Basso",
  "limiti": "…",
  "protocolli_attivati": ["documentale", "interpretativo"],
  "conflitti_rilevati": "…",
  "turni_usati": 0,
  "casi_storici_richiamati": []
}
```
