# Lezioni dallo sviluppo di Dettami: problemi, cause, soluzioni e regole per la prossima app Android

Progetto: **Dettami**, app Android di dettatura vocale (pallino flottante, accessibilità, Whisper e Google sul dispositivo).
Periodo: 7 dicembre 2026, dalla versione 1.0 alla 1.2.4.
Dispositivo di prova: Samsung Galaxy S25 Ultra (SM-S938B), One UI 9.0, **Android 17**.
Installazione: APK caricato a mano (niente Play Store).

**Uso di questo documento:** prima di iniziare una nuova app Android, Claude legge la **Parte C (lista di controllo)** e applica le regole della **Parte B** fin dalla prima versione.

---

## Parte A. Riassunto in una pagina

| # | Problema visto dall'utente | Causa | Soluzione definitiva |
|---|---|---|---|
| 1 | La base scelta (whisperIME) non supportava il modello voluto | Usa TensorFlow Lite con i soli modelli base e small | whisper.cpp collegato direttamente (sottomodulo git) |
| 2 | "App bloccata per proteggere il tuo dispositivo" (Play Protect) | APK esterno con accessibilità e microfono | Spegnere per un attimo "Analizza le app con Play Protect", installare, riaccendere |
| 3 | Accessibilità: "All'app è stato negato l'accesso" | Impostazioni con restrizioni per le app installate da file | Info app > menu ⋮ > Consenti impostazioni con restrizioni |
| 4 | L'app si chiude premendo "Scarica" (versione 1.0) | Era stato tolto il permesso INTERNET; il DownloadManager di sistema lo richiede | Mai togliere INTERNET se si usa il DownloadManager; poi download fatto dall'app stessa |
| 5 | "Si chiude ancora" anche dopo le correzioni | Sul telefono restava installata una versione vecchia; non c'era modo di vederlo | Numero di versione nel titolo; installazione pulita (disinstalla e reinstalla) |
| 6 | Chiusure senza messaggio | Servizio in primo piano rifiutato da Android 17: il sistema chiude l'app e il codice non può intercettarlo | Niente `startForegroundService` per il download; download dentro l'app con schermo acceso |
| 7 | Correzioni "alla cieca" per molte versioni | Nessun registro degli errori nell'app | Registro errori, motivi di chiusura Android (ApplicationExitInfo) e traccia dei passi, mostrati in rosso con "Copia" |
| 8 | Trascrizione lenta (circa 10 s) | Whisper Turbo sul processore del telefono | Modello Small (circa 5 volte più veloce), trascrizione a pezzi durante le pause |
| 9 | Versione veloce ma "trascrizione sbagliata" | Riduzione del contesto (audio_ctx): veloce sulla voce sintetica, imprecisa sul parlato vero | Tolta; si prova sempre con la voce reale |
| 10 | "Non ho sentito parole" con il pallino dentro WhatsApp | Android 17 dà audio muto alle app in secondo piano | Servizio in primo piano di tipo microfono durante la registrazione |
| 11 | "Non ho sentito parole" con Google anche col microfono in primo piano | Il riconoscimento Google gira in un processo di sistema separato, che non riceve il microfono | L'audio lo registra l'app e lo passa a Google (EXTRA_AUDIO_SOURCE); se Google tace, trascrive Whisper |
| 12 | "Errore del riconoscimento Google (5)" | Il canale audio veniva chiuso prima che Android lo consegnasse a Google | Il canale resta aperto fino alla sessione successiva |
| 13 | Problemi residui con il pallino | Conflitto con un'altra app di dettatura (Aqua Voice) che usa accessibilità e microfono | Spegnere l'accessibilità dell'altra app durante l'uso e le prove. **Dopo questo l'app è risultata perfetta.** |

---

## Parte B. Problemi in dettaglio (causa, soluzione, regola)

### B1. Scelta della base tecnica
- **Problema:** il piano prevedeva whisperIME come base. whisperIME usa TensorFlow Lite e offre solo i modelli base e small: niente large-v3-turbo.
- **Soluzione:** whisper.cpp (licenza MIT) come sottomodulo git fissato a una versione (v1.9.6), con un ponte JNI scritto da zero.
- **Regola:** prima di scegliere una libreria di base, verificare nel suo codice (build.gradle, URL dei modelli) che supporti davvero il modello e la funzione richiesti. Non fidarsi della descrizione del progetto.

### B2. Ambiente di compilazione nel cloud
- **Problemi:** nessun Android SDK preinstallato; download degli archivi da GitHub bloccato dal proxy per i repository non collegati; nessun emulatore (niente KVM e nessuna immagine ARM).
- **Soluzioni:**
  - SDK, NDK 27 e CMake installati con `sdkmanager` (dl.google.com raggiungibile);
  - librerie esterne prese con `git clone` o come sottomodulo, che il proxy consente;
  - motore nativo provato sul computer del container con un piccolo programma Java che carica lo stesso ponte JNI e trascrive audio italiano generato con espeak-ng.
- **Regola:** quello che non si può provare nel container (interfaccia, permessi, microfono, comportamento di Android 17) va considerato **non verificato**. Va detto all'utente prima di consegnare, non dopo.

### B3. Repository pubblico e chiave di firma
- **Problema:** il repository è **pubblico**, quindi la chiave di firma non può stare nel codice. Il salvataggio automatico della chiave nei segreti di GitHub è stato bloccato dal sistema di permessi.
- **Soluzione:** chiave generata fuori dal repository e consegnata all'utente con la password. Il workflow GitHub Actions usa i segreti solo se presenti; altrimenti firma con la chiave di debug.
- **Regola:** all'inizio controllare se il repository è pubblico (`gh api repos/OWNER/REPO --jq .private`). Creare la chiave **una sola volta** e firmare sempre con quella: con una chiave diversa l'aggiornamento non si installa sopra la versione esistente.

### B4. Installazione su Samsung con Android 17
- **Problema 1:** il programma di installazione "non parte". Era Play Protect che bloccava in silenzio l'app (accessibilità + microfono = permessi sensibili).
- **Soluzione 1:** Play Store > foto profilo > Play Protect > ingranaggio > spegnere "Analizza le app con Play Protect", installare, riaccendere.
- **Problema 2:** "All'app è stato negato l'accesso" attivando l'accessibilità.
- **Soluzione 2:** Impostazioni > App > [app] > menu ⋮ > **Consenti impostazioni con restrizioni**. La voce compare solo **dopo** il primo rifiuto.
- **Altri passi utili:** spegnere "Gestisci app se non utilizzate", altrimenti Android toglie i permessi dopo settimane di inattività; batteria "Senza restrizioni".
- **Regola:** questi passi vanno nella guida d'installazione **fin dalla prima consegna**, nell'ordine giusto, con il testo esatto dei messaggi che l'utente vedrà.

### B5. Permessi tolti per privacy che rompono le funzioni di sistema
- **Problema:** per privacy era stato tolto il permesso INTERNET, perché il download era affidato al DownloadManager di sistema. Ma il DownloadManager **rifiuta** le app senza INTERNET: eccezione e chiusura su "Scarica".
- **Soluzione:** INTERNET rimesso. Poi il download è stato spostato dentro l'app (HttpURLConnection, ripresa con `Range`, controllo SHA-256, modello salvato nella memoria interna).
- **Regola:** prima di togliere un permesso, verificare quali servizi di sistema usati dall'app lo richiedono (DownloadManager richiede INTERNET). La privacy si garantisce con il codice (nessuna connessione propria) e con l'informativa, non togliendo permessi necessari.

### B6. Aggiornamenti che non entrano
- **Problema:** l'utente continuava a vedere chiusure già corrette. Sul telefono era rimasta una versione vecchia (aggiornamento bloccato o file sbagliato in Download), e non c'era modo di accorgersene.
- **Soluzione:** numero di versione nel titolo dell'app ("Dettami 1.0.8"); installazione pulita (disinstallare, cancellare i vecchi APK da Download, installare).
- **Regola:** **dalla prima versione** il numero di versione deve essere visibile nella schermata principale. A ogni segnalazione la prima domanda è "che versione vedi nel titolo?". Nella cartella di consegna va **un solo APK**, l'ultimo.

### B7. Servizi in primo piano su Android 14-17
- **Problema:** per il download era stato usato `startForegroundService` con un servizio di tipo dataSync. Se Android rifiuta il primo piano e il servizio si chiude senza `startForeground`, **il sistema chiude l'app** con un'eccezione che il codice non può intercettare ("startForegroundService() did not then call startForeground()").
- **Soluzione:** download senza servizio in primo piano (thread nell'app, schermo tenuto acceso). Per il microfono: `startService` seguito da `startForeground(..., FOREGROUND_SERVICE_TYPE_MICROPHONE)` dentro un try/catch. Se Android rifiuta, l'app non viene chiusa.
- **Nota di onestà:** la causa esatta delle chiusure della 1.0.4-1.0.7 non è stata confermata da un registro. Si sono risolte dopo la rimozione del servizio e l'installazione pulita.
- **Regola:** non usare mai `startForegroundService` se non è garantito che `startForeground` vada a buon fine. Preferire `startService` + `startForeground` protetto. Per lavori lunghi avviati dall'utente con l'app aperta, nessun servizio.

### B8. Diagnostica assente: correzioni alla cieca
- **Problema:** per diverse versioni l'utente poteva solo dire "si chiude". Ogni correzione era un'ipotesi.
- **Soluzione (1.0.8):**
  - registro degli errori Java;
  - **ApplicationExitInfo**: Android conserva il motivo di ogni chiusura, anche quelle forzate dal sistema e i crash nativi;
  - traccia degli ultimi passi eseguiti;
  - tutto mostrato in un riquadro rosso con il pulsante "Copia errore".
- **Regola:** la diagnostica va inclusa **nella prima versione**, non dopo il primo problema. Ogni dettatura (o operazione lenta) mostra anche i **tempi** delle singole fasi.

### B9. Velocità contro precisione della trascrizione
- **Problema:** Whisper large-v3-turbo sul processore del telefono impiegava circa 10 secondi per una frase di 10 secondi. Le app concorrenti (Aqua, Wispr) usano server con schede grafiche e stanno sotto i 3 secondi.
- **Tentativo sbagliato:** la riduzione del contesto dell'encoder (`audio_ctx`) dava tutta l'accelerazione (misurato: 23,2 s contro 9,8 s). Il testo era identico sulla **voce sintetica**, ma sul parlato vero l'utente ha trovato errori.
- **Soluzione:**
  - riduzione del contesto tolta;
  - modello **Small** predefinito: misurato circa **5 volte** più veloce del Turbo (4,8 s contro 22,8 s nel container);
  - trascrizione a pezzi durante le pause mentre si parla;
  - Turbo selezionabile per i testi importanti.
- **Ottimizzazioni neutre mantenute:** flash attention, niente timestamp, compilazione -O3 con istruzioni dotprod, fp16 e i8mm.
- **Regola:** ogni ottimizzazione della trascrizione si misura su **voce reale**, mai solo su voce sintetica. Prima di proporre un motore, dichiarare la stima di velocità **sul dispositivo** e confrontarla con quella delle app che l'utente conosce.

### B10. Microfono in secondo piano su Android 17
- **Problema 1:** con il pallino dentro WhatsApp, "Non ho sentito parole". Android 17 fornisce audio muto alle app che non sono in primo piano.
- **Soluzione 1:** servizio in primo piano di tipo microfono, avviato **prima** di aprire il microfono e solo durante la registrazione.
- **Problema 2:** con il riconoscimento di Google, anche col microfono in primo piano concesso ("SÌ"), solo silenzio. Il riconoscitore gira in un processo di sistema separato.
- **Soluzione 2:** l'audio lo registra l'app e lo passa a Google con `EXTRA_AUDIO_SOURCE` (Android 13+). Se Google non restituisce testo ma l'audio contiene parlato, lo stesso audio va a Whisper e l'app passa a Whisper in modo permanente.
- **Problema 3:** "Errore del riconoscimento Google (5)" (ERROR_CLIENT). Il lato di lettura del canale audio veniva chiuso subito dopo `startListening`, ma Android consegna la richiesta a Google un attimo dopo.
- **Soluzione 3:** il canale resta aperto fino alla sessione successiva o alla fine.
- **Regola:** per ogni funzione che usa il microfono da un'app non in primo piano (accessibilità, pallino, notifica), prevedere da subito un servizio di tipo microfono e mostrare nel messaggio d'errore lo stato del primo piano e il livello dell'audio. Un descrittore di file passato in un Intent non va chiuso finché il destinatario non l'ha ricevuto.

### B11. Inserimento del testo nelle altre app
- **Problema:** in app come WhatsApp il campo si aggiorna con un piccolo ritardo. La verifica immediata falliva e il testo finiva anche negli appunti, con un avviso inutile.
- **Soluzione:** ricontrollo fino a 3 volte a 150 ms prima di ripiegare sugli appunti.
- **Regola:** dopo `ACTION_SET_TEXT`, verificare con un breve ritardo; usare gli appunti solo come riserva.

### B12. Conflitto con altre app dello stesso tipo
- **Problema:** con Aqua Voice attiva (anch'essa con accessibilità, pallino e microfono), Dettami aveva silenzi e pallini sovrapposti.
- **Soluzione:** spegnere l'accessibilità di Aqua Voice durante l'uso e le prove. **Dopo questo passo l'utente ha confermato che l'app è perfetta.**
- **Regola:** all'inizio chiedere quali app simili sono installate (dettatura, tastiere, pulitori, app che chiudono le altre app). Nella guida va il passo "spegni le app concorrenti durante la prova".

### B13. Allucinazioni di Whisper
- **Problema noto:** sul silenzio Whisper in italiano può scrivere frasi inventate come "Sottotitoli creati dalla comunità Amara.org".
- **Soluzione:** registrazioni troppo brevi o silenziose scartate; filtro delle frasi tipiche e delle annotazioni tra parentesi quadre.

### B14. Metodo di lavoro con l'utente
- **Problema:** troppe versioni consegnate di fila (1.0 → 1.2.4 in poche ore), ognuna con un'ipotesi. L'utente si è stancato, e alcune versioni non erano nemmeno installate.
- **Regole:**
  - una correzione per versione, con il numero nel titolo;
  - prima di correggere, chiedere **il dato** (versione, riquadro rosso, riga dei tempi), non una descrizione;
  - le domande all'utente devono essere eseguibili: "apri l'app e fai uno screenshot **senza** premere niente";
  - dire chiaramente cosa è stato verificato e cosa no.

---

## Parte C. Lista di controllo per la prossima app Android (da applicare alla prima richiesta)

### C1. Prima di scrivere codice
1. **Dispositivi e versione di Android esatti** (Impostazioni > Info sul telefono > Informazioni software). Android 17 ha regole più rigide su microfono e servizi in primo piano.
2. **Repository pubblico o privato.** Se pubblico: nessuna chiave, password o dato personale nel codice.
3. **Chiave di firma:** crearla una volta, consegnarla all'utente, usarla per sempre.
4. **App simili già installate** (stesso tipo di funzione, pulitori, "Force Stop"): da spegnere durante le prove.
5. **Permessi sensibili** (accessibilità, microfono, SMS, notifiche): attendersi Play Protect e le impostazioni con restrizioni; scrivere subito la guida.
6. **Verificare la libreria di base** nel suo codice, non nel README.
7. **Stimare le prestazioni sul dispositivo** e confrontarle con le app che l'utente usa già. Se il divario è grande, dirlo prima e proporre le alternative.

### C2. Da includere nella versione 1
1. Numero di versione nella schermata principale.
2. Registro errori + ApplicationExitInfo + traccia dei passi, con il pulsante "Copia errore".
3. Schermata Diagnostica: permessi, servizi attivi, risorse scaricate, tempi dell'ultima operazione.
4. Tutti i gestori dei pulsanti dentro un try/catch che salva l'errore invece di chiudere l'app.
5. Download grandi fatti dall'app (ripresa con Range, controllo SHA-256, memoria interna), più l'alternativa "scarica con Chrome e importa".
6. Microfono in secondo piano: servizio di tipo microfono con `startService` + `startForeground` protetto; messaggio con lo stato del primo piano e il livello audio.
7. Nessun `startForegroundService` non garantito; nessun descrittore di file chiuso prima della consegna.
8. Mai togliere permessi richiesti dai servizi di sistema usati.

### C3. Prove prima di consegnare
1. Compilazione e test unitari nel container; push a ogni passo che compila.
2. Motori nativi provati nel container con un programma di prova, su **voce reale** quando possibile.
3. Controllo dell'APK: permessi effettivi (`aapt2 dump permissions`), firma (`apksigner verify`), versione.
4. Security review del codice.
5. Dichiarare all'utente cosa non è stato provato sul dispositivo.

### C4. Guida d'installazione (sempre, in quest'ordine)
1. Cancellare i vecchi APK da Download e tenere solo l'ultimo.
2. Play Protect: spegnere l'analisi, installare, riaccendere.
3. Aprire l'app e controllare il numero di versione nel titolo.
4. Permessi (microfono, notifiche).
5. Impostazioni con restrizioni: Info app > ⋮ > Consenti; poi attivare l'accessibilità.
6. Spegnere "Gestisci app se non utilizzate"; batteria "Senza restrizioni".
7. Spegnere le app concorrenti durante la prova.
8. In caso di problemi: mandare il riquadro rosso o la riga della Diagnostica.

---

## Parte D. Cronologia delle versioni di Dettami

| Versione | Cambiamento principale | Esito sul telefono |
|---|---|---|
| 1.0 | Prima versione completa, senza permesso INTERNET | Chiusura su "Scarica" |
| 1.0.1 | INTERNET rimesso, registro errori | Non installata (rimasta la 1.0) |
| 1.0.2 | Download fatto dall'app con servizio in primo piano | Non verificata |
| 1.0.3 | Servizio microfono per Android 17 | Non verificata |
| 1.0.4 | Inserimento più affidabile | Chiusura |
| 1.0.5 | Errori intercettati | Chiusura |
| 1.0.6 | Download senza servizio in primo piano | Chiusura (probabile versione vecchia rimasta) |
| 1.0.7 | Download con Chrome + importazione | Chiusura segnalata |
| 1.0.8 | Diagnostica automatica, installazione pulita | **Download riuscito; dettatura funzionante ma lenta (circa 10 s)** |
| 1.1.0 | Riduzione del contesto, trascrizione a pezzi | Veloce ma imprecisa |
| 1.2.0 | Motore Google sul telefono | "Non ho sentito parole" |
| 1.2.1 | Servizio microfono anche per Google | Primo piano SÌ, ma silenzio |
| 1.2.2 | Audio dell'app passato a Google, ripiego su Whisper | Errore Google 5 |
| 1.2.3 | Canale audio corretto | Funzionante ma lenta |
| 1.2.4 | Modello Small predefinito, Google saltato se non funziona | **Perfetta, dopo aver spento Aqua Voice** |

Codice: `progetti/dettatura-vocale/android/`. Piano ed esiti: `progetti/dettatura-vocale/PIANO.md`. Guida utente: `progetti/dettatura-vocale/GUIDA-INSTALLAZIONE.md`.
