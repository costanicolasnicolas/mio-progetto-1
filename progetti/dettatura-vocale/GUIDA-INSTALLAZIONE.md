# Dettami: guida d'installazione

Per Samsung Galaxy S25 Ultra e Galaxy Tab S8 Ultra. Servono circa 15-20 minuti per ogni dispositivo.
Su ciascuno si ripetono gli stessi passi.

## Cosa serve
- Il file `dettami-1.0.apk` (lo stesso per telefono e tablet).
- Wi-Fi per scaricare il modello vocale: circa 574 MB sul telefono e 190 MB sul tablet, una volta sola.

## 1. Installare l'APK
1. Copia `dettami-1.0.apk` sul dispositivo (Google Drive, cavo USB o Quick Share dal PC).
2. Aprilo con **Archivio** (My Files) o dalla notifica di download.
3. Se compare "Per motivi di sicurezza il telefono non può installare app sconosciute":
   tocca **Impostazioni** e attiva **Consenti da questa fonte** per l'app che stai usando.
4. Tocca **Installa**.
5. Se compare **Auto Blocker** ("Blocco automatico"), installare app esterne è bloccato:
   vai in Impostazioni > Sicurezza e privacy > Auto Blocker, spegnilo, installa l'app e poi riaccendilo.
6. Se Google Play Protect avvisa che l'app è sconosciuta, scegli **Installa comunque**.
   L'avviso compare perché l'app non viene dal Play Store.

## 2. Permessi e modello (dentro l'app)
1. Apri **Dettami**.
2. Sezione 1: tocca **Concedi microfono e notifiche** e consenti entrambi.
3. Sezione 2: controlla il modello già selezionato.
   - Telefono: **Large v3 Turbo**.
   - Tablet: **Small**.
4. Tocca **Scarica** e aspetta che compaia "Scaricato e verificato".
   Il download continua anche se esci dall'app.
   L'app controlla l'impronta SHA-256 del file: se il file è corrotto lo elimina e chiede di riscaricarlo.

## 3. Attivare il pallino (accessibilità)
1. Nell'app tocca **Apri impostazioni accessibilità**.
2. Vai su **App installate** (o "Servizi installati"), poi **Dettami**, e attiva l'interruttore.
3. **Se l'interruttore è grigio o compare "All'app è stato negato l'accesso"** ("Impostazione con restrizioni"), Android blocca l'accessibilità per le app installate fuori dal Play Store. Per sbloccarla:
   - Impostazioni > App > **Dettami**.
   - Tocca il menu **⋮** in alto a destra e poi **Consenti impostazioni con restrizioni**. Conferma con l'impronta o il PIN.
   - La voce ⋮ compare solo **dopo** aver provato almeno una volta ad attivare l'accessibilità e aver ricevuto il rifiuto.
   - Torna all'accessibilità e attiva Dettami.
4. Android mostra un avviso perché l'app "può vedere lo schermo". In pratica Dettami usa due sole informazioni:
   - se la tastiera è aperta;
   - al momento di inserire il testo, il campo in cui stai scrivendo.

   Il codice dell'app non apre connessioni: il permesso Internet serve solo al gestore download di Android per scaricare il modello.

## 4. Batteria (importante sui Samsung)
Senza questo passo, One UI può chiudere il servizio e il pallino sparisce.
1. Impostazioni > App > **Dettami** > **Batteria** > **Senza restrizioni**.
2. Impostazioni > Assistenza dispositivo > Batteria > **Limiti utilizzo in background**:
   controlla che Dettami non sia tra le app "in sospensione" o "in sospensione profonda".

## 5. Correzione AI con Gemini Nano (solo S25 Ultra)
1. Apri Dettami > **Diagnostica**.
2. Leggi la riga "Gemini Nano":
   - **disponibile**: la correzione completa è già attiva;
   - **scaricabile**: tocca **Scarica Gemini Nano** (lo scarica il sistema, AICore);
   - **non supportato**: è il caso normale sul Tab S8 Ultra; si usa solo il filtro a regole.
3. Se resta "errore di AICore", aggiorna **Android AICore** e **Private Compute Services** dal Play Store e riprova.
4. In qualsiasi caso la dettatura funziona; senza Gemini Nano manca solo la correzione avanzata.

## Come si usa
- Apri un campo di testo qualsiasi: sopra la tastiera compare il **pallino viola**.
- **Tocca** il pallino per iniziare. Diventa **corallo** e pulsa: parla.
- **Tocca** di nuovo per fermare. Il pallino diventa **ambra** mentre trascrive, poi il testo appare nel campo.
- Puoi **trascinare** il pallino dove preferisci: la posizione viene ricordata.
- La registrazione si ferma da sola dopo **5 minuti**.
- Se un'app non accetta il testo, compare "Testo copiato": tieni premuto nel campo e scegli **Incolla**.
- Se il pallino non compare in un'app, usa la **notifica fissa**: tocca **Registra**, parla, poi tocca **Ferma**.

## Problemi frequenti
- **Il pallino non compare mai.** Controlla in Diagnostica la riga "Accessibilità attiva".
  Se dice NO, rifai il passo 3 e poi il passo 4.
- **"Microfono non disponibile".** Un'altra app (chiamata, registratore) sta usando il microfono, oppure manca il permesso.
- **La trascrizione è lenta.** È normale con registrazioni lunghe.
  Sul tablet usa il modello Small. Sul telefono puoi passare a Small se preferisci la velocità alla precisione.
- **Compare "Non ho sentito parole".** La registrazione era troppo corta o troppo silenziosa.

## Aggiornamenti
Per installare una versione nuova sopra quella vecchia senza perdere le impostazioni, l'APK nuovo deve essere firmato **con la stessa chiave** (file `dettami.jks` e la sua password).
Conserva la chiave in un posto sicuro e privato, **mai nel repository pubblico**.
Se la chiave va persa, bisogna disinstallare l'app e reinstallarla da capo.

## Privacy, in breve
- L'audio resta in memoria solo durante la trascrizione: non viene salvato su file e non esce dal dispositivo.
- L'app ha il permesso Internet solo perché il gestore download di Android lo richiede per scaricare il modello Whisper. Il codice di Dettami non apre connessioni proprie.
- La libreria ML Kit di Google, usata per Gemini Nano, potrebbe inviare a Google statistiche d'uso anonime (non verificato); il testo dettato resta sul dispositivo. Per escluderla del tutto, spegni la Correzione AI.
- Gemini Nano gira sul dispositivo tramite AICore di Google.
- I backup dell'app sono disattivati.

## Licenze
- Motore di trascrizione: whisper.cpp, licenza MIT, © The ggml authors.
- Modelli Whisper: OpenAI, licenza MIT, nel formato ggml.
- Correzione: Google ML Kit GenAI Proofreading (beta).
