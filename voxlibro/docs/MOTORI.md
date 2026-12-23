# Scelta del motore vocale (dicembre 2026)

## Metodo

Stesso brano italiano letto da tutti i candidati. Tre misure:

1. **Errori di parola**: il parlato viene ritrascritto da Whisper small e confrontato col testo. Una quota è rumore del trascrittore ("Gepetto" per "Geppetto").
2. **Giudizio alla cieca**: un modello Gemini vota clip in ordine casuale. In ogni gruppo c'è un narratore umano di controllo (LibriVox, pubblico dominio), riconosciuto come umano tutte le volte.
3. **Velocità e RAM** su CPU da server a 2 thread. Non sono valori da telefono.

Limite: il giudice è una AI, con 2 votazioni per clip e oscillazioni di circa mezzo punto. **La conferma finale spetta all'orecchio di chi usa l'app.**

## Risultato

| Motore | Voto alla cieca (umano = 9,0-9,5) | Errori di parola | Tempo di calcolo per 1 s di audio | Dimensione | Android | Licenza |
|---|---|---|---|---|---|---|
| **Pocket TTS italiano, pesi 2026** | 8,8 / 8,6 / 8,5 (tre voci migliori), 7,3-8,2 le altre | 3-10% | 0,5-0,7 s | 157 MB con 10 voci | sì | CC BY 4.0 |
| Kokoro 82M | 8,3-8,6 (Sara) | 4-6% | 0,3 s | 325 MB | serve eSpeak (GPL) | Apache 2.0 + GPL |
| Supertonic 3 | 6,7-7,9 | 4-9%, con ripetizioni e "Gheppetto" | 0,3 s | 145 MB | sì | OpenRAIL-M |
| Piper Serena | 6,1 | 7% | 0,2 s | 109 MB | serve eSpeak (GPL) | CC BY 4.0 + GPL |
| Piper Paola | 5,2 | 20% | 0,04 s | 61 MB | serve eSpeak (GPL) | CC0 + GPL |
| Chatterbox, Qwen3-TTS, VoxCPM2 e simili | non provati | | | da 1 a oltre 4 GB | troppo pesanti per un telefono | varie |

Punteggi da 1 a 10 per lo scopo di questa app (sintesi personale delle misure, non un'altra misura):

| | Pocket | Kokoro | Supertonic | Piper |
|---|---|---|---|---|
| Qualità della voce | 9 | 8 | 7 | 5 |
| Pronuncia | 9 | 8 | 7 | 7 |
| Prosodia | 8 | 7 | 6 | 5 |
| Varietà di voci italiane | 8 | 3 | 7 | 4 |
| Velocità | 6 | 7 | 8 | 10 |
| Libertà di licenza | 9 | 6 | 7 | 6 |

Le voci Piper Miro e Dii sono escluse: licenza non commerciale. Escluse anche le voci Kyutai "cosette" e "jean" (Expresso ed EARS, non commerciali), "rafael" e "juergen" (provenienza non chiara).

## Cosa si è scoperto per strada

- Le conversioni ONNX di Pocket TTS in circolazione contengono i **pesi di aprile 2026**: in italiano saltano parole ("Bravo Geppetto" diventava "Bravo"). I pesi ufficiali aggiornati non lo fanno. `tools/aggiorna_pocket.py` li trapianta nei grafi esistenti.
- La compressione int8 non peggiora l'accuratezza: 9,8% contro 10,7% dei pesi pieni, differenza nel rumore di misura.
- La memoria del modello, fissa a 1000 passi, ora si adatta alla frase (in genere 200-300): su una frase tipo il calcolo scende da 1,9 a 1,1 s a parità di voce.
- ONNX Runtime per Android **dalla 1.30 contiene telemetria** e chiede il permesso INTERNET. L'app usa la 1.23.2.

## Possibile salto di qualità

Voci italiane progettate con Qwen3-TTS (sintetiche, nessuna persona reale) e usate come riferimento per il vecchio Pocket hanno ottenuto 8,5 e sono state scambiate per umane. Per usarle con il modello nuovo serve il codificatore ufficiale, che Kyutai distribuisce solo a chi accetta le condizioni su https://huggingface.co/kyutai/pocket-tts.
