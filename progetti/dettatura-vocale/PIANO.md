# Piano: app di dettatura vocale (versione base + correzione AI)

Deciso con l'utente il 07/12/2026. Lavoro tecnico: fuori dal sistema J.A.R.V.I.S.

## Obiettivo
App Android personale, gratuita per sempre, senza abbonamenti né server.
Dispositivi: Samsung Galaxy S25 Ultra (1 TB) e Galaxy Tab S8 Ultra.
Installazione manuale da APK (niente Play Store).

## Funzioni (e SOLO queste)
1. Pallino flottante che compare quando si apre la tastiera e sparisce quando si chiude
   (AccessibilityService: rileva la finestra della tastiera / il campo di testo attivo;
   overlay "Mostra sopra altre app"). Funziona accanto alla tastiera Samsung.
2. Tocco per iniziare a registrare, tocco per fermare (NON tenere premuto).
   Il pallino cambia colore mentre registra. Stop automatico dopo 5 minuti.
3. Trascrizione sul dispositivo con Whisper (whisper.cpp), lingua italiana, senza internet.
   Modello scaricato dall'app al primo avvio (non dentro l'APK):
   - S25 Ultra: large-v3-turbo quantizzato (~550 MB, stima)
   - Tab S8 Ultra: small (~190 MB, stima)
   Selettore del modello nelle impostazioni.
4. Correzione AI con interruttore (acceso/spento):
   - Livello 1, filtro a regole (telefono e tablet): toglie "ehm", "uhm", "cioè",
     "allora" a inizio frase e parole ripetute di seguito.
   - Livello 2, ML Kit GenAI Proofreading (Gemini Nano, sul dispositivo): punteggiatura,
     maiuscole, grammatica. Italiano supportato secondo la documentazione Google;
     S25 Ultra nell'elenco dei dispositivi; Tab S8 Ultra NO (lì solo il filtro).
     Libreria in beta: se non disponibile, si usa solo il filtro.
5. Inserimento del testo nel campo tramite accessibilità; se l'app lo rifiuta,
   copia negli appunti e avviso "incolla".
6. Notifica fissa con pulsante "Registra" come riserva per le app dove il pallino non compare.
7. Schermata diagnostica: permessi attivi, modello scaricato, Gemini Nano disponibile.

## Esclusi (lista per il futuro)
Dizionario personale (prima aggiunta consigliata), scorciatoie vocali, stili per app,
comando "invia", dizionario che impara, modifica a voce, testo in tempo reale.

## Scelte tecniche
- Base del motore Whisper: woheller69/whisperIME (licenza MIT, conservare l'avviso di copyright).
  Verificare la versione di Whisper usata e il supporto a large-v3-turbo; se manca,
  collegare direttamente whisper.cpp.
- Kotlin, minSdk 29 (Android 10).
- Nessun permesso internet tranne il download del modello; l'audio non esce mai dal dispositivo.
- Accessibilità: leggere solo il campo attivo, niente altro.
- Nome, icona e colori propri (non "Aqua", non "Flow").
- Compilazione: nel container se si installano gli strumenti Android, altrimenti GitHub Actions
  (.github/workflows) che produce l'APK come artifact.
- Prima della consegna: security-review sul codice.

## Ordine di lavoro
1. Copiare il motore Whisper da whisperIME, compilare un APK minimo.
2. Pallino + accessibilità + tocco on/off + inserimento/copia.
3. Correzione AI (filtro, poi Gemini Nano).
4. Notifica di riserva, diagnostica, stop automatico.
5. Controllo di sicurezza, guida d'installazione in italiano (sblocco "impostazioni con
   restrizioni", accessibilità, ottimizzazione batteria Samsung).
Salvare e fare push a ogni passo che compila.

## Stime (non misurate)
2,5-4 ore di lavoro. Utente: ~15-20 minuti per installare e dare i permessi su ciascun dispositivo.

## Riassunto della discussione (perché queste scelte)
- **Motivo del progetto:** l'utente non vuole più abbonamenti mensili per la dettatura.
  Riferimenti studiati: Aqua Voice (Pro 8-12 $/mese, modello proprietario "Avalon" sui loro
  server, pallino flottante con AccessibilityService) e Wispr Flow (Pro 12-15 $/mese,
  gratis su Android solo temporaneamente). Entrambi mandano l'audio ai loro server.
- **Niente reverse engineering:** si replicano le funzioni, non il codice; usate solo fonti
  pubbliche. Nome, icona e colori propri.
- **Pallino invece di tastiera vocale:** l'utente vuole tenere la tastiera Samsung; il pallino
  è ciò che usano Aqua e Wispr.
- **Tocco on/off:** richiesta esplicita dell'utente ("non lo devo tenere premuto").
- **Whisper sul dispositivo:** gratis per sempre, nessun limite di parole, audio privato.
  Scartate API cloud (Groq/OpenAI) perché a pagamento e contro l'obiettivo.
- **whisperIME come base:** verificato su GitHub (MIT, attivo). Scartati WhisperBoard
  (la versione nota è per iOS), Sayboard (Vosk, fermo dal 2025), whisper-to-input (usa server).
- **Correzione AI:** unica funzione extra scelta dall'utente. Gemini Nano gratis e offline
  sul S25; sul tablet solo il filtro. Gemini online scartato (gratuità non garantita).
- **Funzioni escluse:** l'utente vuole solo l'essenziale; si aggiungono dopo, una alla volta.
- **Quota:** piano Claude Pro con margine ampio; Opus 5.5 Medio; sessione nuova per
  risparmiare contesto.

## Esito della costruzione (07/12/2026)
- App costruita con il nome **Dettami** (pacchetto `app.dettami`, versione 1.0); codice in `android/`.
- **Scostamento dal piano:** whisperIME usa TensorFlow Lite con i soli modelli base e small, senza large-v3-turbo.
  Come previsto dal piano, whisper.cpp è collegato direttamente: sottomodulo git v1.9.6, licenza MIT.
  Da whisperIME non è stato copiato codice, quindi non serve riportare il suo avviso di copyright.
- I modelli sono fissati a un commit del repository Hugging Face e controllati con SHA-256:
  large-v3-turbo q5_0 da **574 MB**, small q5_1 da **190 MB** (dimensioni misurate).
- Versione 1.0.1: il permesso INTERNET è stato rimesso, perché il DownloadManager rifiuta le app che non lo hanno (era la causa del crash su "Scarica"). Il codice dell'app non apre connessioni proprie.
- Versione 1.0.2: il download lo fa l'app stessa (servizio con notifica di avanzamento, ripresa e controllo SHA-256), senza il gestore download di sistema; il modello è salvato nella memoria interna dell'app.
- Versione 1.0.3: servizio in primo piano di tipo "microfono" durante la registrazione (Android 17, inasprimento audio in background); numero di versione nel titolo dell'app. Dispositivo di prova: S25 Ultra con One UI 9.0 e Android 17.
- Versione 1.0.4: inserimento più affidabile nelle app che aggiornano il campo in ritardo (niente copia inutile negli appunti). Verifiche fatte nel container: ponte JNI + whisper.cpp su audio italiano sintetico (8,2 s trascritti in 4,7 s con small su CPU x86), flag ARM attivi nella build, download ripreso a metà accettato dal server (risposta 206 dopo il reindirizzamento).
- Versione 1.0.5: il download non dipende più dal servizio in primo piano (se Android 17 lo rifiuta, scarica comunque con l'app aperta); errori di notifiche e pulsanti intercettati e mostrati invece di chiudere l'app.
- Versione 1.0.6: tolto il servizio in primo piano dal download (quando Android 17 rifiutava il primo piano, il sistema chiudeva l'app con "startForegroundService did not call startForeground"); download nell'app con schermo acceso; servizio microfono avviato con startService, che non può causare quel crash.
- Versione 1.0.7: strada alternativa al pulsante Scarica: download del modello con Chrome e pulsante "Importa il modello da file" (controllo dimensione e SHA-256).
- Versione 1.0.8: diagnostica automatica delle chiusure (ApplicationExitInfo di Android + traccia degli ultimi passi), mostrata in rosso all'apertura con pulsante Copia.
- Security review: nessuna vulnerabilità sopra la soglia.
- Guida: `GUIDA-INSTALLAZIONE.md`. Workflow di riserva: `.github/workflows/dettami-apk.yml`.
- Versione 1.1.0 (velocità): flash attention, niente timestamp, contesto dell'encoder proporzionale alla durata,
  build -O3 con i8mm. Misura nel container (CPU x86, turbo q5_0, frase italiana di 8,2 s): da 24,6 s a 9,8 s,
  testo identico. Inoltre trascrizione a pezzi durante le pause mentre si parla: allo stop resta solo l'ultimo pezzo.
  Tempi di ogni dettatura visibili in Prova e in Diagnostica. Tempo segnalato dall'utente sul S25 con la 1.0.8: circa 10 s.
- Versione 1.2.0: su richiesta dell'utente (1.1.0 troppo lenta e imprecisa) motore principale = riconoscimento vocale
  di Google sul dispositivo (SpeechRecognizer on-device, offline, sessioni consecutive fino allo stop);
  Whisper resta come alternativa. Tolta la riduzione del contesto (audio_ctx): dava tutta l'accelerazione della 1.1.0
  (misurato: 23,2 s senza contro 9,8 s con) ma peggiorava la precisione.
- Versione 1.2.1: anche il motore Google parte dopo il servizio "microfono" in primo piano (in WhatsApp la 1.2.0 riceveva solo silenzio); il messaggio "Non ho sentito parole" mostra se il primo piano è stato concesso.
- Versione 1.2.2: con la 1.2.1 il primo piano era concesso ma Google riceveva comunque silenzio (il riconoscimento gira in un processo di sistema). Ora Dettami registra e passa l'audio a Google (EXTRA_AUDIO_SOURCE, Android 13+); se Google restituisce vuoto e l'audio contiene parlato, lo stesso audio va a Whisper. Il messaggio di errore mostra il livello del microfono.
- Versione 1.2.3: errore Google 5 (ERROR_CLIENT) causato dalla chiusura troppo anticipata del canale audio (il lato di lettura veniva chiuso prima che Android lo consegnasse a Google); ora resta aperto fino alla sessione successiva. Se Google dà errore, la registrazione continua e allo stop trascrive Whisper.
- Versione 1.2.4: modello predefinito Small (misurato nel container: 4,8 s contro 22,8 s del Turbo sulla stessa frase, circa 5 volte più veloce); se Google restituisce vuoto con parlato presente, l'app passa a Whisper in modo permanente (prima si perdevano fino a 4 s ad aspettarlo); finché Small non è scaricato si usa il modello già presente.
