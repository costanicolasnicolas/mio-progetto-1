---
name: trascrivi
description: Trascrive in testo file audio o video (vocali, registrazioni, lezioni, webinar, riunioni) con Whisper in locale, gratis e senza inviare i file all'esterno. Usare quando l'utente carica un audio o un video e chiede una trascrizione, un riassunto o un verbale.
---

# Trascrizione con Whisper (locale)

1. Se il file è un video o un formato insolito (.ogg dei vocali WhatsApp), Whisper lo
   legge comunque tramite ffmpeg; non serve convertirlo.
2. Comando (modello `small` = buon compromesso su CPU; `turbo` più preciso ma più lento):

```bash
whisper "<file>" --language Italian --model small --output_format txt --output_dir "<cartella di lavoro>"
```

3. Rileggi il testo: nomi propri e termini tecnici possono essere sbagliati; segnalali.
4. Durata indicativa su CPU: 10-30 minuti per un'ora di audio [S]. Per file lunghi,
   lancia il comando in background.
5. Privacy: registrare una persona senza saperlo può violare il GDPR; se il contenuto
   riguarda terzi, ricordalo all'utente.
6. Limiti: nessun costo. L'hook `controllo_limiti.py` avvisa se lo spazio su disco è
   sotto la soglia di `strumenti/limiti.json`; se chiede una notifica, inviala con
   PushNotification.
