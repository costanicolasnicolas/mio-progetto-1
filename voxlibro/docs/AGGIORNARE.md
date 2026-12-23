# Aggiornare l'app

## Firma

Android accetta un aggiornamento solo se è firmato con la stessa chiave. Conserva `voxlibro.jks` e `keystore.properties` in un posto sicuro e **mai nel repository**. Se si perdono, chi ha l'app deve disinstallarla (perdendo libreria e segnalibri) e reinstallarla.

Per firmare: copia `keystore.properties` nella cartella del progetto e correggi `storeFile` con il percorso della chiave.

## Nuova versione

1. In `app/build.gradle.kts` aumenta `versionCode` di 1 e aggiorna `versionName`.
2. `./gradlew testOfflineDebugUnitTest assembleOfflineRelease`
3. Installa il nuovo APK sopra il vecchio: libri, segnalibri e posizioni restano.

Se cambiano le tabelle in `Db.kt`, aumenta la versione del database e scrivi una migrazione.

## Nuovi modelli

1. Aggiorna i percorsi in `tools/prepara.sh` e rieseguilo in una cartella vuota.
2. In `tools/genera_catalogo.py` aumenta il numero di versione del modello: l'app reinstallerà i file e scarterà l'audio in cache.
3. Riesegui i test e **ascolta** i campioni.

## Librerie

Non portare `onnxruntime-android` alla 1.30 o successive senza controllare il manifest: contengono telemetria.
