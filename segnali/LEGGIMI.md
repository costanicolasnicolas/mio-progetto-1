# Radar segnali

Ogni mattina (circa 06:47) una GitHub Action legge 13 fonti pubbliche su AI, startup e tendenze,
tiene le notizie che contengono le parole chiave di `config.json` e:

- salva il riepilogo in `segnali/AAAA/MM/AAAA-MM-GG.md`;
- lo invia su Telegram, se sono impostati i segreti `TELEGRAM_BOT_TOKEN` e `TELEGRAM_CHAT_ID`.

Non usa token Claude né AI: solo filtri per parole chiave. I titoli sono **segnali da verificare**, non fatti.

- Cambiare fonti o parole chiave: modificare `config.json` (peso più alto = più importanza).
- Prova locale senza salvare né inviare: `python3 segnali/raccogli.py --prova`.
- Avvio manuale: scheda **Actions** del repository → "Radar segnali" → "Run workflow".
- Analisi: `/visione segnali della settimana` — S.T.A.R.K. legge i file di questa cartella.
- Attenzione: il repository è **pubblico**, quindi anche questi riepiloghi lo sono. Non inserire dati personali.
