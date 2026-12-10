# Guida ai progetti AI per clienti

> Lista di controllo per sviluppare un assistente AI, un'app o un sistema di contenuti per un cliente (locale, negozio, studio, attività).
> Nata dalla lettura di due guide gratuite di Automate Pro (`docs/risorse/strati-guida.pdf`, `docs/risorse/regia-guida.pdf`), integrata con gli strati legale e commerciale che le guide non coprono.
> **Data di stesura: 05/12/2026.** Modelli, prezzi, specifiche (MCP) e norme cambiano in fretta: all'avvio di ogni progetto reale si riverificano le fonti e si aggiorna questa data.
> Le fonti citate dalle guide NON sono state aperte e controllate in fase di stesura: sono punti di partenza, non fonti verificate.

Sicurezza dell'app (14 attacchi tipici e come chiuderli): `docs/sicurezza-app-ai.md`.

Chi la usa: **J.A.R.V.I.S.** quando un quesito riguarda lo sviluppo per un cliente; **H.O.M.E.R.** per fattibilità, architettura e costi; gli aspetti legali, fiscali e di prezzo passano a F.R.I.D.A.Y., E.D.I.T.H., J.O.C.A.S.T.A. e K.A.R.E.N.

---

## Parte A — Gli 8 strati di un assistente AI (guida "Strati")

Ogni strato esiste perché senza di lui qualcosa si rompe. **Ordine di costruzione consigliato** (diverso da quello della guida): prima i test (A8), poi A1-A3, permessi (A5) insieme agli strumenti (A4), poi il resto.

| Strato | Cosa si rompe senza | Cosa fare in pratica |
|---|---|---|
| **A1 Modello** | Nessuna AI | Provare 2-3 modelli su 20 domande vere del cliente. Chiave API per progetto, mai nel codice, con tetto di spesa. Uno grande per i casi difficili, uno piccolo per i facili. |
| **A2 System prompt** | Consiglia il concorrente, esce dal tema | Ruolo + azienda + pubblico + tono + argomenti ammessi + cosa non fare mai + "se non lo sai, dillo e passa a una persona". In un file con data, versione e autore. |
| **A3 Documenti (RAG)** | Inventa regole, prezzi, limiti | Partire dai documenti che generano più domande. Ricerca per significato **+ per parole esatte** (codici, numeri). Far citare la fonte. Documento aggiornato = pezzi vecchi cancellati. |
| **A4 Strumenti / MCP** | Può solo parlare, non agire | Prima strumenti **in sola lettura**. Azioni che muovono soldi o mandano messaggi solo con conferma. Uno strumento = una cosa. Limiti giornalieri e di importo. |
| **A5 Permessi e identità** | Chiunque legge tutto (es. buste paga) | Tabella ruolo → cosa legge → cosa fa. Ogni chiamata usa l'identità di chi chiede (OAuth), mai una chiave amministratore unica. Clienti esterni verificati con il loro accesso, mai con un numero scritto in chat. |
| **A6 Guardrail** | Prompt injection (OWASP LLM01) | Contenuto esterno (mail, allegati, web) = testo da analizzare, mai istruzioni. Azioni pericolose sempre con conferma umana. Dati personali mascherati in risposte e log. **I filtri non bastano: la difesa vera è architetturale** (chi legge contenuti esterni non ha strumenti distruttivi). |
| **A7 Cache e router** | Costi che esplodono nei picchi | Parti fisse in testa (prompt caching). Router: modello piccolo per il facile. Le domande più frequenti spesso non richiedono AI (basta lo strumento). **Cache delle risposte mai condivisa tra utenti diversi** quando la risposta dipende dalla persona. |
| **A8 Osservabilità e test** | Errori senza spiegazione | Una traccia per conversazione (domanda, pezzi recuperati, strumenti, risposta, tempi, costo). 30-50 domande vere con risposta giusta, incluse quelle che hanno già fatto sbagliare. Nessuna modifica online se i test non passano. Tracce in standard (OpenTelemetry GenAI). |

Strati aggiuntivi non coperti dalla guida:

- **A9 Passaggio a una persona**: chi riceve il caso, con quale contesto, in quanto tempo, in quali orari.
- **A10 Minimo sufficiente**: molti casi si risolvono con A2 + A3 + A9 [S]. Si aggiunge uno strato solo quando si vede il guasto che risolve.

Fonti indicate dalla guida (non verificate):
- Scelta del modello — platform.claude.com/docs/en/about-claude/models/choosing-a-model
- System prompt — platform.claude.com/docs/en/build-with-claude/prompt-engineering/system-prompts
- Contextual Retrieval — www.anthropic.com/news/contextual-retrieval
- Tool use — platform.claude.com/docs/en/agents-and-tools/tool-use/overview
- MCP — modelcontextprotocol.io/docs/getting-started/intro ; autorizzazione: modelcontextprotocol.io/specification/2026-07-28/basic/authorization
- Agenti efficaci — www.anthropic.com/engineering/building-effective-agents
- OWASP LLM01 — genai.owasp.org/llmrisk/llm01-prompt-injection/
- Mitigare jailbreak — platform.claude.com/docs/en/test-and-evaluate/strengthen-guardrails/mitigate-jailbreaks
- Prompt caching — platform.claude.com/docs/en/build-with-claude/prompt-caching
- Test — platform.claude.com/docs/en/test-and-evaluate/develop-tests
- OpenTelemetry GenAI — opentelemetry.io/docs/specs/semconv/gen-ai/gen-ai-spans/

---

## Parte B — Il metodo di lavoro (guida "REGIA")

Vale per qualsiasi progetto, non solo per i video.

1. **File "azienda" del cliente**: chi sono, a chi parlano, prove vere con la fonte, colori del marchio. **Solo fatti dimostrabili**, niente slogan. Compilato con domande una alla volta.
2. **Un file per ogni passo** del lavoro (brief, bozza, struttura, versione finale, controlli).
3. **Punti di approvazione del cliente** dove cambiare costa poco: dopo il brief/copione, dopo la struttura, prima del rilascio. Senza "sì" non si va avanti.
4. **Parole che non si possono sbagliare** (nome, prezzo, indirizzo, orari, allergeni) scritte nel brief e controllate in automatico nel risultato.
5. **Controlli automatici prima di dire "fatto"**; un hook impedisce di chiudere se l'ultimo risultato ha controlli rossi.
6. **Testare i controlli** rompendo apposta un risultato buono. Limite: trova solo i difetti previsti; non prova che trovi quelli imprevisti.
7. **Revisore separato**: un secondo agente che non ha fatto il lavoro lo esamina con brief e regole.
8. **Ogni correzione diventa una regola** (in un file regole) o, se misurabile, un controllo automatico.
9. **Versioni mai sovrascritte** (v1, v2…).
10. **Il verde non basta**: controlli verdi = tecnicamente pulito, non "pronto". Lo sguardo umano finale resta obbligatorio.

Solo per i video: repository indicato dalla guida `github.com/AutoMate-OS/ciak-video-system` (MIT, non ispezionato). Avvertenze della guida, da riverificare: Remotion gratis solo fino a 3 dipendenti; onetake non utilizzabile per lavoro. Costi di voce sintetica e musica non dichiarati.

**Sicurezza**: prima di aprire con Claude Code un repository di terzi, leggere CLAUDE.md, `.claude/settings.json` e ogni script degli hook (partono da soli). Meglio una cartella isolata.

---

## Parte C — Strato legale e commerciale (assente nelle guide)

Da affrontare con il Collegio **sul caso concreto**, non in astratto. Tutti i riferimenti qui sotto sono **da verificare** al momento del progetto.

| Tema | Domanda da chiudere | Specialista |
|---|---|---|
| Responsabilità | Se l'AI sbaglia (allergene, prezzo, rimborso), chi risponde? Clausole e limiti nel contratto. | F.R.I.D.A.Y. |
| Informazioni critiche | Allergeni e dati obbligatori (es. Reg. UE 1169/2011, da verificare): l'AI cita solo la scheda ufficiale del cliente, mai improvvisa. | F.R.I.D.A.Y. |
| Privacy (GDPR) | Titolare e responsabile del trattamento, contratto con il fornitore del modello, conservazione dei log. | F.R.I.D.A.Y. |
| AI Act (Reg. UE 2024/1689) | Obblighi di trasparenza (l'utente sa che parla con un'AI; contenuti sintetici). Verificare date di applicazione ed eventuali rinvii. | F.R.I.D.A.Y. |
| Pubblicità | Claim dimostrabili (pubblicità ingannevole, Codice del consumo). | F.R.I.D.A.Y. |
| Diritti | Licenze di musica, immagini, font e librerie per uso commerciale. | F.R.I.D.A.Y. / H.O.M.E.R. |
| Prezzo | Sviluppo una tantum + canone; chi paga i costi API variabili; tetto di spesa. | J.O.C.A.S.T.A. / K.A.R.E.N. |
| Manutenzione | Chi aggiorna documenti, menu, orari; frequenza dei test; tempi di intervento. | H.O.M.E.R. |
| Fisco | Inquadramento di chi fattura lo sviluppo e trattamento dei costi API. | E.D.I.T.H. |

### C.1 Vendere il risultato invece del software: attività riservate in Italia

Contesto: tesi di J. Bek (Sequoia), "Services: The New Software" (sequoiacap.com/article/services-the-new-software, letta il 05/12/2026): "The next $1T company will be a software company masquerading as a services firm"; "For every dollar spent on software, six are spent on services" (dato **senza fonte** nell'articolo). Bek investe in alcune delle aziende che cita come esempio.

In Italia i servizi più ricchi della lista sono spesso **riservati**. Analisi di F.R.I.D.A.Y. del 05/12/2026, **non validata da U.L.T.R.O.N.**: da riverificare su Normattiva prima di qualsiasi uso.

| Servizio venduto "finito" | Riservato? | Norma | Stato verifica | Strada lecita per un'impresa non iscritta |
|---|---|---|---|---|
| Buste paga, adempimenti lavoro | Sì, con eccezioni | L. 12/1979, art. 1 | VERIFICATO PARZIALMENTE | Software al datore; CED con assistenza di un professionista abilitato; convenzione o STP con consulente del lavoro |
| Ricerca e selezione del personale | Sì (autorizzazione + albo, sez. d) | D.Lgs. 276/2003, art. 4 | VERIFICATO PARZIALMENTE | Software all'azienda che seleziona da sé; partnership con agenzia autorizzata |
| Contabilità e dichiarazioni | In parte | DPR 322/1998 art. 3; D.Lgs. 139/2005 | NON VERIFICATO | Preparare contabilità e bozze; invio e visto tramite intermediario abilitato (commercialista, CAF, STP) |
| Contratti e consulenza legale | In parte (zona grigia) | L. 247/2012 art. 2; art. 348 c.p. | NON VERIFICATO | Modelli standard e software liberi; contratto su misura solo con revisione e firma di un avvocato |
| Pratiche per conto terzi | In parte (licenza) | TULPS art. 115 | NON VERIFICATO | Agenzia d'affari con licenza; settori speciali con iscrizione propria |

Regola pratica: **"AI + professionista iscritto che firma e risponde"** (STP, art. 10 L. 183/2011, NON VERIFICATO, o rete/convenzione), mai "AI al posto del professionista". Servizi senza riserva (contenuti, marketing, data entry, assistenza clienti) si possono vendere come risultato in proprio. Strutturazione societaria: richiede validazione umana prima dell'attuazione; verificare con professionista abilitato.

---

## Parte D — Le domande che il cliente ci farà (dobbiamo saper rispondere)

1. Quale modello usa e si può cambiare senza rifare tutto?
2. Dove sono le istruzioni, chi le cambia, c'è lo storico delle versioni?
3. Da quali documenti risponde, come si aggiornano, cita la fonte?
4. Quali azioni fa da solo e quali passano da una persona? Limite di importo?
5. Vede tutto o solo quello che può vedere chi chiede?
6. Cosa succede se una mail o un allegato contiene istruzioni nascoste?
7. Come restano sotto controllo i costi quando le domande raddoppiano?
8. Se sbaglia, si vede la traccia? Quali test girano prima di ogni modifica?

Se a una domanda la risposta è "non serve", quello strato manca.

---

## Parte E — Avvio rapido di un progetto

1. Raccogliere il file "azienda" del cliente (Parte B, punto 1) e 20-50 domande vere.
2. Scrivere i test (A8) prima di tutto il resto.
3. Costruire il minimo: A1 + A2 + A3 + A9.
4. Punto di approvazione del cliente.
5. Aggiungere A4-A7 solo se servono, con A5 e A6 insieme ad A4.
6. Chiudere la Parte C con il Collegio prima del rilascio.
7. Dopo ogni errore: regola o controllo (Parte B, punto 8).
