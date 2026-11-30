#!/usr/bin/env python3
"""
Dibattito AI: più modelli lavorano in automatico su un argomento
finché un giudice non dichiara la soluzione soddisfacente.

Uso:
  python3 dibattito.py "il tuo argomento" [--giri 6] [--soglia 8]

Gli agenti si configurano nella lista AGENTI qui sotto.
Ogni provider usa la sua chiave da variabile d'ambiente:
  GEMINI_API_KEY, OPENAI_API_KEY, DEEPSEEK_API_KEY,
  ANTHROPIC_API_KEY, OPENROUTER_API_KEY
Solo librerie standard di Python: nessuna installazione.
"""
import argparse, json, os, re, sys, time, urllib.request, urllib.error
from datetime import datetime

# ---------------------------------------------------------------- AGENTI
# Cambia provider/modello per mettere a confronto AI diverse.
# Esempio con modelli diversi:
#   {"nome": "Costruttore", "provider": "openai",   "modello": "gpt-5"},
#   {"nome": "Critico",     "provider": "deepseek", "modello": "deepseek-reasoner"},
#   {"nome": "Verificatore","provider": "anthropic","modello": "claude-sonnet-5-5"},
AGENTI = [
    {"nome": "Costruttore", "provider": "gemini", "modello": "gemini-3.5-flash",
     "ruolo": "Proponi soluzioni concrete e pratiche. Migliora la proposta tenendo conto delle critiche."},
    {"nome": "Critico", "provider": "gemini", "modello": "gemini-3.5-flash",
     "ruolo": "Cerca errori, rischi, punti deboli e alternative migliori. Sii severo ma costruttivo."},
    {"nome": "Verificatore", "provider": "gemini", "modello": "gemini-3.5-flash",
     "ruolo": "Controlla fatti, numeri e fattibilità. Segnala tutto ciò che è non verificato o inventato."},
]
GIUDICE = {"nome": "Giudice", "provider": "gemini", "modello": "gemini-3.5-flash"}

# ---------------------------------------------------------------- PROVIDER
def _post(url, headers, body, tentativi=4):
    data = json.dumps(body).encode()
    for i in range(tentativi):
        try:
            req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json", **headers})
            with urllib.request.urlopen(req, timeout=180) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            msg = e.read().decode()[:300]
            if e.code in (429, 500, 502, 503) and i < tentativi - 1:
                # 429 = troppe richieste/quota: attesa lunga; 5xx = server sovraccarico
                time.sleep((30 if e.code == 429 else 5) * (i + 1)); continue
            raise RuntimeError(f"HTTP {e.code}: {msg}")
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            if i < tentativi - 1:
                time.sleep(5 * (i + 1)); continue
            raise RuntimeError(f"rete: {e}")

def _chiave(nome):
    k = os.environ.get(nome)
    if not k:
        raise RuntimeError(f"Manca la variabile d'ambiente {nome}")
    return k

OPENAI_COMPAT = {  # provider con API in stile OpenAI
    "openai": ("https://api.openai.com/v1/chat/completions", "OPENAI_API_KEY"),
    "deepseek": ("https://api.deepseek.com/chat/completions", "DEEPSEEK_API_KEY"),
    "openrouter": ("https://openrouter.ai/api/v1/chat/completions", "OPENROUTER_API_KEY"),
}

def chiedi(agente, sistema, testo):
    p, m = agente["provider"], agente["modello"]
    if p == "gemini":
        # in questo ambiente la chiave viene iniettata dal proxy: basta un valore fittizio
        k = os.environ.get("GEMINI_API_KEY", "dummy")
        r = _post(f"https://generativelanguage.googleapis.com/v1beta/models/{m}:generateContent",
                  {"x-goog-api-key": k},
                  {"systemInstruction": {"parts": [{"text": sistema}]},
                   "contents": [{"role": "user", "parts": [{"text": testo}]}]})
        return "".join(x.get("text", "") for x in r["candidates"][0]["content"]["parts"])
    if p == "anthropic":
        r = _post("https://api.anthropic.com/v1/messages",
                  {"x-api-key": _chiave("ANTHROPIC_API_KEY"), "anthropic-version": "2023-06-01"},
                  {"model": m, "max_tokens": 4000, "system": sistema,
                   "messages": [{"role": "user", "content": testo}]})
        return "".join(b.get("text", "") for b in r["content"])
    if p in OPENAI_COMPAT:
        url, env = OPENAI_COMPAT[p]
        r = _post(url, {"Authorization": f"Bearer {_chiave(env)}"},
                  {"model": m, "messages": [{"role": "system", "content": sistema},
                                            {"role": "user", "content": testo}]})
        return r["choices"][0]["message"]["content"]
    raise RuntimeError(f"Provider sconosciuto: {p}")

# ---------------------------------------------------------------- LOGICA
BASE = ("Fai parte di un gruppo di AI che lavora in squadra per trovare la migliore soluzione "
        "a un problema. Scrivi in italiano, in modo conciso (max 250 parole). "
        "Non inventare dati, norme o fonti: se non sei sicuro, dillo. Il tuo ruolo: ")

PROMPT_GIUDICE = """Sei il giudice di un gruppo di AI. Leggi il problema, la soluzione attuale e gli interventi
del giro. Scrivi la NUOVA soluzione migliore integrando le osservazioni valide, poi valutala.
Rispondi SOLO con JSON valido, senza altro testo:
{"soluzione": "testo completo della soluzione aggiornata, in italiano",
 "punteggio": <intero 0-10: quanto è completa, corretta e attuabile>,
 "problemi_aperti": ["problemi ancora irrisolti, vuoto se nessuno"],
 "istruzioni_prossimo_giro": "su cosa devono concentrarsi gli agenti"}"""

def estrai_json(t):
    m = re.search(r"\{.*\}", t, re.S)
    return json.loads(m.group(0)) if m else None

def dibatti(argomento, giri_max=6, soglia=8, log=print):
    soluzione, focus, storia = "(ancora nessuna)", "Proponi una prima soluzione.", []
    migliore = (-1, "")
    stallo = 0
    for giro in range(1, giri_max + 1):
        log(f"\n=== GIRO {giro} ===")
        interventi = []
        for a in AGENTI:  # ogni agente vede anche gli interventi precedenti dello stesso giro
            ctx = "\n\n".join(f"[{x['nome']}]: {x['testo']}" for x in interventi) or "(nessuno ancora)"
            testo = (f"PROBLEMA: {argomento}\n\nSOLUZIONE ATTUALE:\n{soluzione}\n\n"
                     f"FOCUS DI QUESTO GIRO: {focus}\n\nINTERVENTI GIÀ FATTI IN QUESTO GIRO:\n{ctx}\n\n"
                     "Il tuo contributo:")
            try:
                r = chiedi(a, BASE + a["ruolo"], testo).strip()
            except Exception as e:
                r = f"(errore: {e})"
            interventi.append({"nome": a["nome"], "testo": r})
            log(f"\n--- {a['nome']} ({a['provider']}/{a['modello']}) ---\n{r}")
        if all(x["testo"].startswith("(errore") for x in interventi):
            log("\nSTOP: tutti gli agenti hanno dato errore (controlla chiavi e modelli)."); break
        tutto = "\n\n".join(f"[{x['nome']}]: {x['testo']}" for x in interventi)
        verdetto = None
        for _ in range(2):
            try:
                verdetto = estrai_json(chiedi(GIUDICE, PROMPT_GIUDICE,
                    f"PROBLEMA: {argomento}\n\nSOLUZIONE ATTUALE:\n{soluzione}\n\nINTERVENTI:\n{tutto}"))
                if verdetto: break
            except Exception as e:
                log(f"(errore giudice: {e})")
        if not verdetto:
            log("Giudice senza risposta valida: passo al giro successivo."); continue
        soluzione = verdetto.get("soluzione", soluzione)
        punteggio = int(verdetto.get("punteggio", 0))
        aperti = verdetto.get("problemi_aperti", [])
        focus = verdetto.get("istruzioni_prossimo_giro", focus)
        storia.append({"giro": giro, "interventi": interventi, "verdetto": verdetto})
        log(f"\n>>> SOLUZIONE DOPO IL GIRO {giro}:\n{soluzione}")
        log(f"\n>>> GIUDICE: punteggio {punteggio}/10 | problemi aperti: {len(aperti)}")
        for p in aperti: log(f"    - {p}")
        # criteri di arresto
        if punteggio > migliore[0]:
            migliore, stallo = (punteggio, soluzione), 0
        else:
            stallo += 1
        if punteggio >= soglia and not aperti:
            log("\nSTOP: soluzione approvata dal giudice."); break
        if stallo >= 2:
            log("\nSTOP: nessun miglioramento per 2 giri consecutivi."); break
    else:
        log("\nSTOP: raggiunto il numero massimo di giri.")
    return migliore, storia

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("argomento")
    ap.add_argument("--giri", type=int, default=6)
    ap.add_argument("--soglia", type=int, default=8)
    a = ap.parse_args()
    os.makedirs("risultati", exist_ok=True)
    nome = f"risultati/dibattito_{datetime.now():%Y%m%d_%H%M%S}.md"
    def log(s):
        print(s, flush=True)
        with open(nome, "a") as f: f.write(s + "\n")
    log(f"ARGOMENTO: {a.argomento}")
    (punti, sol), storia = dibatti(a.argomento, a.giri, a.soglia, log)
    log(f"\n\n######## SOLUZIONE FINALE ({punti}/10) ########\n{sol}")
    print(f"\nTrascrizione salvata in {nome}")

if __name__ == "__main__":
    main()
