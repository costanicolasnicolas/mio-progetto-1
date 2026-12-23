# Architettura

    file scelto -> importer -> testo per capitolo su disco -> Segmenter -> ItalianNormalizer -> TtsEngine -> AudioCache -> ExoPlayer
                                                                                                         \-> ExportWorker -> WAV / MP3

| Pacchetto | Compito |
|---|---|
| `importer` | PDF (pdfbox), EPUB, DOCX, TXT. Emette un capitolo alla volta: il libro intero non è mai in RAM |
| `text` | Paragrafi, capitoli, intestazioni ripetute, numeri, date, abbreviazioni, romani, dialoghi. Kotlin puro, testabile senza Android |
| `engine` | `TtsEngine` è il contratto; `PocketEngine` e `SupertonicEngine` le implementazioni; `Speech` la catena con controllo di durata |
| `player` | `Narrator` dirige; `SegmentSource` genera l'audio quando ExoPlayer lo chiede; `PlaybackService` parla con blocco schermo, cuffie e Android Auto |
| `export` | Lavoro WorkManager ripartibile segmento per segmento; MP3 con LAME nativo |
| `data` | Room, impostazioni, ricerca nel testo |
| `net` | `ModelSource`: unico punto che può usare la rete, e solo nella variante `rete` |

## Scelte

- **Generazione progressiva.** Ogni frase è una sorgente `vox://capitolo/segmento`. ExoPlayer tiene da 45 s a 2 minuti di anticipo: è il suo buffer a decidere quando generare.
- **Guardia contro le derive.** La durata attesa si conosce dai caratteri. Se il risultato è fuori scala si ritenta fino a 3 volte con un altro seme e si tiene il migliore.
- **Posizione in caratteri**, non in secondi: sopravvive al cambio di voce e di velocità.
- **Il testo del libro non cambia**: la normalizzazione tocca solo ciò che va al motore.
- **Prova del "senza rete".** `verificaOffline` fa fallire la build se nel manifest finale ricompare INTERNET o un componente di telemetria.

## Aggiungere un motore

1. Implementare `TtsEngine` (un metodo: testo e voce in ingresso, audio in uscita).
2. Aggiungere un valore a `EngineKind` e una riga in `EngineFactory`.
3. Descrivere modello e voci in `tools/genera_catalogo.py` e rigenerare il catalogo.

## Limiti noti

- I PDF scansionati non si leggono: manca l'OCR.
- Il modello non distingue i personaggi: rende domande ed esclamazioni, non cambia voce nei dialoghi.
- Nessuna marcatura degli accenti per gli omografi ("àncora" e "ancòra").
- L'impaginazione a più colonne può mescolare le righe.
