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
