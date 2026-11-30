# Dibattito tra AI esterne (prototipo, accantonato)

Prototipo del 29/11/2026: ChatGPT, DeepSeek, Claude e Gemini discutono tra loro su un tema.
Accantonato dall'utente a favore della Tavola Rotonda del Collegio (`/tavola`).

- `tavolo.py`: tavolo di discussione con voto e consenso (versione più recente).
- `dibattito.py`: prima versione con ruoli fissi e giudice.

Uso: `python3 tavolo.py "Titolo" "Domanda"` (servono le chiavi API dei provider;
prova senza costi: `--test`). Solo libreria standard di Python.
Attenzione: tutto ciò che si scrive viene inviato ai server dei provider.
