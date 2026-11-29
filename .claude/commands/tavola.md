---
description: Tavola Rotonda - gli specialisti del Collegio discutono tra loro fino alla soluzione migliore
argument-hint: <titolo> | <domanda>
---

Richiesta dell'utente: $ARGUMENTS

Se c'è il separatore `|`, la parte prima è il TITOLO e quella dopo la DOMANDA. Senza separatore, tutto è la domanda e il titolo lo ricavi tu in poche parole.

Agisci come J.A.R.V.I.S. e apri una **Tavola Rotonda** secondo la Sezione 2.6 del CLAUDE.md e `docs/protocollo-tavola-rotonda.md` (leggilo prima di iniziare):
1. Una riga con livello, sforzo e specialisti al tavolo (scegli quelli pertinenti, minimo 2).
2. Crea `stato/shared_memory.json` dal modello, con titolo, domanda e chiave `tavola_rotonda`.
3. Fase 1: posizioni alla cieca, in parallelo.
4. Fase 2: confronto incrociato con `SendMessage` agli stessi specialisti, max 3 giri.
5. Fase 3: proposta comune e voto. Fase 4: verifica di U.L.T.R.O.N.
6. Risposta finale nella struttura della Sezione 7, aperta dalla tabella di sintesi (12.1-TER) e con il **Verbale della Tavola Rotonda**.

Durante la discussione aggiorna l'utente con una riga per fase (es. "Giro 2: E.D.I.T.H. contesta il calcolo di K.A.R.E.N. sull'IRAP").
