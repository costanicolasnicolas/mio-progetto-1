# Test eseguiti (22-23 dicembre 2026)

Tre ambienti:

- **PC**: test JVM e Robolectric, con modelli e voce veri. 28 su 28 superati, più 2 della variante `rete`.
- **Android 11 emulato** senza accelerazione hardware: funziona come un telefono ma è decine o centinaia di volte più lento. I tempi non sono indicativi.
- **Telefono fisico: nessuna prova.** Non era disponibile.

## I 12 punti richiesti

| # | Prova | Esito | Dove e come |
|---|---|---|---|
| 1 | PDF di 500 pagine | superato | PC: 2,1 s, 10 capitoli, 14.000 righe su 14.000, intestazioni e numeri rimossi. Android emulato: completato, 211 MB di memoria |
| 2 | EPUB | superato | PC: indice, note, accenti, HTML malformato, DRM rifiutato |
| 3 | Libro di oltre 10 ore | **parziale** | PC: 838.851 caratteri (17,5 ore stimate) importati e divisi, un capitolo alla volta. L'ascolto continuo per 10 ore non è stato fatto |
| 4 | Schermo spento | superato | Android emulato: la voce avanza con lo schermo spento, servizio in primo piano |
| 5 | Ripresa dopo la chiusura | **parziale** | Posizione salvata su database ogni 5 secondi e verificata. Non provata la chiusura forzata a metà lettura |
| 6 | Modalità aereo | superato in modo indiretto | La variante `offline` non ha il permesso INTERNET, quindi la condizione è sempre quella |
| 7 | WAV | superato | Android emulato: file valido, a 1,5x dura 2/3 dell'originale, testo riconosciuto dal trascrittore |
| 8 | MP3 | superato | Android emulato: file valido con titolo, album e traccia, testo riconosciuto |
| 9 | Cambio voce in lettura | superato | Android emulato |
| 10 | Nessuna comunicazione di rete | superato | Android emulato: 0 byte durante la lettura |
| 11 | Memoria | superato | Android emulato: 211 MB durante il PDF da 500 pagine, 375 MB durante la sintesi |
| 12 | Stabilità prolungata | **non eseguito** | Serve un telefono reale |

La build di rilascio (ottimizzata con R8) è stata provata su Android emulato in versione x86_64: avvio, installazione delle voci, importazione di un PDF, apertura del lettore. L'APK consegnato contiene lo stesso codice con le sole librerie arm64, mai eseguite.

Variante `rete` (PC): download reale di Supertonic interrotto e ripreso, controllo SHA-256, tre voci comprese correttamente dal trascrittore, rimozione, blocco in modalità solo offline.

Altre prove superate: collegamento al servizio come Android Auto (elenco libri, tracce, comandi), 14 frasi su 14 lette per intero secondo il trascrittore, percorso completo dell'interfaccia in chiaro e scuro, impronte SHA-256 dei modelli, tokenizer identico all'originale.

## Motore neurale dentro Android

Superato su Android emulato: "Buonasera a tutti" generato dal motore nativo e riconosciuto correttamente dal trascrittore, 375 MB di memoria (PSS). La CPU emulata ha impiegato 500 s per 1,1 s di audio: il dato dice solo che funziona, **non quanto è veloce su un telefono**.

Lo stesso codice Kotlin, con gli stessi modelli e la stessa versione di ONNX Runtime, genera voce sul PC: 61 s di audio in 23-27 s con 2 thread.

## Difetti trovati dai test e corretti

1. ONNX Runtime recente includeva telemetria e il permesso INTERNET: sostituito, con un controllo nella build.
2. Il modello vocale in circolazione saltava parole: pesi aggiornati.
3. Esportazione con velocità diversa da 1x interrotta da un errore.
4. Dall'auto partiva l'ultimo libro ascoltato al posto di quello scelto.
5. Lettura dei PDF lentissima su Android.
6. Un aggiornamento del modello non sostituiva i file già installati: ora decide l'impronta dei file.
7. Un file non più leggibile chiudeva l'app: ora compare un messaggio.
8. Pulsante "capitolo successivo" schiacciato, testo non letto troppo tenue.

## Ripetere le prove

    ./gradlew testOfflineDebugUnitTest
    ./gradlew assembleOfflineDebug assembleOfflineDebugAndroidTest   # poi installare i due APK e:
    adb shell am instrument -w it.voxlibro.app.test/androidx.test.runner.AndroidJUnitRunner

I test 3, 4 e 5 su dispositivo generano la voce sul momento; su un emulatore lento conviene prima copiare `app/build/test-cache` nella cache dell'app.
