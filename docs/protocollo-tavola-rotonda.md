# PROTOCOLLO TAVOLA ROTONDA
# Discussione tra gli specialisti del Collegio fino alla soluzione migliore

> Richiamato da CLAUDE.md, Sezione 2.6. Lo leggono J.A.R.V.I.S. e ogni specialista
> quando J.A.R.V.I.S. apre una Tavola Rotonda.

## 1. Perché esiste

In modalità normale ogni specialista risponde una volta e J.A.R.V.I.S. unisce le risposte.
Nella Tavola Rotonda gli specialisti **si leggono, si criticano e correggono le proprie posizioni**
finché non convergono sulla soluzione più fattibile, oppure finché il disaccordo non è chiaro e motivato.

Vincolo tecnico: i subagenti non possono parlarsi direttamente (profondità 1).
**J.A.R.V.I.S. fa da moderatore e da "postino"**: porta a ciascuno le posizioni degli altri.
Per non perdere la memoria della discussione, J.A.R.V.I.S. continua lo **stesso** subagente
con `SendMessage` (contesto intatto). Se `SendMessage` non è disponibile, rilancia lo specialista
con il tool Agent includendo nel prompt la sua posizione precedente e quelle degli altri.

## 2. Chi siede al tavolo

- **Moderatore:** J.A.R.V.I.S. Non vota, non prende posizione nel merito, scrive la proposta comune.
- **Partecipanti:** gli specialisti pertinenti (minimo 2, di norma 3-4 tra F.R.I.D.A.Y., E.D.I.T.H., K.A.R.E.N., V.I.S.I.O.N. e, per l'Area Innovazione, S.T.A.R.K., H.O.M.E.R., J.O.C.A.S.T.A.; L.O.K.I. quando serve un attacco sistematico).
- **Giudice:** U.L.T.R.O.N. Non partecipa alla discussione: verifica la proposta finale e il dissenso.

## 3. Fasi

**Fase 1 — Posizioni alla cieca (in parallelo).**
Ogni specialista riceve titolo, domanda e riepilogo (max 500 token, con LA MIA SITUAZIONE se pertinente),
ma **non** le posizioni degli altri. Restituisce il JSON `posizione` (sez. 5).
Scopo: evitare che il primo a parlare condizioni tutti.

**Fase 2 — Confronto incrociato (max 3 giri).**
A ogni giro J.A.R.V.I.S. manda a ciascuno, via `SendMessage`, le posizioni (o repliche) aggiornate degli altri.
Ogni specialista restituisce il JSON `replica`:
- per ogni altro specialista: cosa accetta, cosa contesta e **perché, con fonte**;
- almeno **una critica sostanziale** per giro (vietato il "sono d'accordo con tutti");
- la propria proposta aggiornata e se ha cambiato idea, con il motivo.
Gli specialisti indipendenti si lanciano nello stesso messaggio (in parallelo).

**Fase 3 — Proposta comune e voto.**
J.A.R.V.I.S. scrive una proposta comune che prende il meglio delle repliche. Dove i pareri divergono,
sceglie l'opzione più fattibile secondo i criteri della sez. 4 e lo dichiara.
Ogni specialista restituisce il JSON `voto`.
- **Consenso** = nessuna obiezione bloccante. Si passa alla Fase 4.
- Con obiezioni bloccanti si torna alla Fase 2, ma solo sulle obiezioni, se restano giri.

**Fase 4 — Verifica di U.L.T.R.O.N.**
U.L.T.R.O.N. riceve proposta comune, voti, dissenso e fonti citate. Audit normale (Sez. 5.1) più:
- controllo che ogni cambio di posizione sia motivato da un argomento o da una fonte, e non dalla pressione della maggioranza;
- verdetto anche sul dissenso: l'obiezione di minoranza è fondata? Se sì, la proposta va corretta.

## 4. Criteri di "soluzione migliore"

La proposta si valuta, in quest'ordine:
1. **Legittimità** — conforme a norma vigente, nessuna struttura elusiva o abusiva (Sez. 11).
2. **Fattibilità** — costi, tempi, risorse, adempimenti realmente sostenibili per chi la deve attuare.
3. **Rischio** — probabilità e gravità di cosa può andare storto; reversibilità.
4. **Efficienza** — risultato economico e fiscale netto.

Una soluzione più efficiente ma meno legittima perde sempre.

## 5. Formati JSON

```json
{"da": "EDITH_Fiscalista", "a": "JARVIS_Orchestratore", "tipo": "posizione",
 "proposta": "soluzione in passi concreti",
 "fattibilita": 0, "rischi": ["…"], "fonti": [{"riferimento": "…", "url": "…"}],
 "punti_aperti": ["cosa serve sapere dagli altri ambiti"]}
```

```json
{"da": "EDITH_Fiscalista", "a": "JARVIS_Orchestratore", "tipo": "replica", "giro": 1,
 "su_altri": [{"specialista": "KAREN_Economista", "accetto": "…", "contesto": "…", "perche": "…", "fonte": "…"}],
 "proposta_aggiornata": "…", "ho_cambiato_idea": false, "motivo_cambio": "",
 "fattibilita": 0}
```

```json
{"da": "EDITH_Fiscalista", "a": "JARVIS_Orchestratore", "tipo": "voto", "giro": 1,
 "accordo": true, "fattibilita": 0,
 "obiezione_bloccante": false, "obiezione": "", "fonte_obiezione": ""}
```

Un'obiezione è **bloccante** solo se la proposta viola una norma, contiene un errore di calcolo
o un rischio alto e irreversibile nel proprio ambito. Le preferenze non sono bloccanti.

## 6. Regole anti-conformismo

- In Fase 1 nessuno vede gli altri.
- Si cambia idea solo per un **argomento o una fonte**, mai perché "lo dicono tutti". Il motivo va scritto.
- Un'obiezione bloccante senza fonte o calcolo a supporto vale come non bloccante.
- J.A.R.V.I.S. non riassume le posizioni ammorbidendole: passa i punti di disaccordo come sono.

## 7. Arresto

- **Consenso** raggiunto, poi U.L.T.R.O.N.
- **3 giri** senza consenso: J.A.R.V.I.S. presenta la tesi di maggioranza e quella di minoranza.
  U.L.T.R.O.N. decide con i criteri della Sezione 4 del CLAUDE.md. Se il conflitto resta irrisolvibile,
  vale "questione controversa", con le tesi contrapposte e il rischio residuo.
- **Stallo**: due giri senza alcun cambio di posizione portano direttamente al verdetto di U.L.T.R.O.N.
- Budget: max ~1.500 token per replica e per voto; totale entro i limiti della Sezione 6.

## 8. Cosa vede l'utente

Nella risposta finale (Sezione 7) compare la sezione **"Verbale della Tavola Rotonda"**:
- tabella delle posizioni iniziali (specialista, proposta in una riga, fattibilità);
- per ogni giro: principali critiche e cambi di posizione, con il motivo;
- voto finale (specialista, accordo sì/no, fattibilità, obiezione);
- dissenso residuo e come lo ha valutato U.L.T.R.O.N.

Lo stato completo della discussione si salva in `stato/shared_memory.json`, chiave `tavola_rotonda`.
