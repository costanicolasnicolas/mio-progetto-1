# VoxLibro

App Android che legge PDF, EPUB, DOCX e TXT con voci neurali italiane, interamente sul telefono.
Gratuita, senza pubblicità, account, telemetria o limiti.

| Variante | Internet | Voci |
|---|---|---|
| `offline` (predefinita) | permesso assente: è Android a impedire le connessioni | 10 voci Pocket TTS incluse nell'APK |
| `rete` | solo per scaricare modelli, su richiesta | le stesse 10, più 3 voci Supertonic scaricabili |

![Lettore](docs/schermate/09-lettore.png) ![Voci](docs/schermate/04-voci.png)

Requisiti: Android 8 o successivo, processore a 64 bit (arm64).

## Compilare

    tools/prepara.sh                      # scarica modelli e LAME, verifica, converte
    ./gradlew testOfflineDebugUnitTest    # test con voce vera
    ./gradlew assembleOfflineRelease      # APK in app/build/outputs/apk/offline/release/

Servono JDK 21, Android SDK 37.1, NDK 28.2 e CMake 4.1.2. Per la firma vedi `docs/AGGIORNARE.md`.

## Documenti

- `docs/MOTORI.md`: confronto dei motori vocali, metodo e punteggi
- `docs/ARCHITETTURA.md`: come è fatta l'app e come aggiungere un motore
- `docs/LICENZE.md`: licenza di ogni modello, voce e libreria
- `docs/TEST.md`: risultati reali, comprese le prove non eseguite
- `docs/AGGIORNARE.md`: firma, nuove versioni, aggiornamento dei modelli
