#!/usr/bin/env python3
"""
TAVOLO AI - ChatGPT, DeepSeek, Claude, Gemini (e altre) discutono tra loro
finché non trovano INSIEME la soluzione più fattibile.

Uso:
  python3 tavolo.py                       (ti chiede titolo e domanda)
  python3 tavolo.py "Titolo" "Domanda"    [--giri 5]

Come funziona:
  1. APERTURA   - ogni AI propone la sua soluzione senza vedere le altre
                  (così non si copiano a vicenda).
  2. DISCUSSIONE- ogni AI legge le altre, dice cosa accetta e cosa no,
                  e aggiorna la sua proposta.
  3. SINTESI    - a turno un'AI diversa scrive la "proposta comune"
                  (nessuna AI fa sempre il capo).
  4. VOTO       - ogni AI vota: d'accordo sì/no, fattibilità 0-10, obiezione.
  5. Se TUTTE sono d'accordo -> fine. Altrimenti nuovo giro sulle obiezioni.
     Al limite dei giri vince la proposta più fattibile, con il dissenso
     residuo scritto in chiaro.

Chiavi (variabili d'ambiente):
  OPENROUTER_API_KEY  -> una sola chiave per ChatGPT, DeepSeek, Claude, Grok...
  GEMINI_API_KEY      -> Gemini diretto (in questo ambiente già collegato)
  OPENAI_API_KEY, DEEPSEEK_API_KEY, ANTHROPIC_API_KEY -> provider diretti
Solo librerie standard di Python.
"""
import argparse, json, os, re, sys, time, urllib.request, urllib.error
from datetime import datetime

# ------------------------------------------------------------ PARTECIPANTI
# Aggiungi o togli righe per cambiare chi siede al tavolo.
# ID modelli OpenRouter presi da https://openrouter.ai/api/v1/models (29/11/2026).
PARTECIPANTI = [
    {"nome": "ChatGPT",  "provider": "openrouter", "modello": "openai/gpt-6.2-sol-pro"},
    {"nome": "DeepSeek", "provider": "openrouter", "modello": "deepseek/deepseek-v4.1-flash"},
    {"nome": "Claude",   "provider": "openrouter", "modello": "anthropic/claude-sonnet-5.5"},
    {"nome": "Gemini",   "provider": "gemini",     "modello": "gemini-3.5-flash"},
    # {"nome": "Grok",   "provider": "openrouter", "modello": "x-ai/grok-4.7"},
    # {"nome": "Mistral","provider": "openrouter", "modello": "mistralai/mistral-large-4-0"},
]

CRITERI = ("costi, tempi, risorse necessarie, rischi, ostacoli legali o pratici, "
           "probabilità che funzioni davvero nella realtà")

# ------------------------------------------------------------ PROVIDER
def _post(url, headers, body, tentativi=4):
    data = json.dumps(body).encode()
    for i in range(tentativi):
        try:
            req = urllib.request.Request(url, data=data,
                                         headers={"Content-Type": "application/json", **headers})
            with urllib.request.urlopen(req, timeout=240) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            msg = e.read().decode(errors="ignore")[:300]
            if e.code in (429, 500, 502, 503, 529) and i < tentativi - 1:
                time.sleep((30 if e.code == 429 else 6) * (i + 1)); continue
            raise RuntimeError(f"HTTP {e.code}: {msg}")
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            if i < tentativi - 1:
                time.sleep(6 * (i + 1)); continue
            raise RuntimeError(f"rete: {e}")

def _chiave(env):
    k = os.environ.get(env)
    if not k:
        raise RuntimeError(f"manca la chiave {env}")
    return k

COMPAT = {
    "openrouter": ("https://openrouter.ai/api/v1/chat/completions", "OPENROUTER_API_KEY"),
    "openai":     ("https://api.openai.com/v1/chat/completions", "OPENAI_API_KEY"),
    "deepseek":   ("https://api.deepseek.com/chat/completions", "DEEPSEEK_API_KEY"),
}

def chiedi(p, sistema, testo):
    prov, mod = p["provider"], p["modello"]
    if prov == "finto":  # solo per test senza chiavi
        return _finto(p, testo)
    if prov == "gemini":
        k = os.environ.get("GEMINI_API_KEY", "dummy")  # qui la inietta il proxy
        r = _post(f"https://generativelanguage.googleapis.com/v1beta/models/{mod}:generateContent",
                  {"x-goog-api-key": k},
                  {"systemInstruction": {"parts": [{"text": sistema}]},
                   "contents": [{"role": "user", "parts": [{"text": testo}]}]})
        return "".join(x.get("text", "") for x in r["candidates"][0]["content"]["parts"])
    if prov == "anthropic":
        r = _post("https://api.anthropic.com/v1/messages",
                  {"x-api-key": _chiave("ANTHROPIC_API_KEY"), "anthropic-version": "2023-06-01"},
                  {"model": mod, "max_tokens": 3000, "system": sistema,
                   "messages": [{"role": "user", "content": testo}]})
        return "".join(b.get("text", "") for b in r["content"])
    if prov in COMPAT:
        url, env = COMPAT[prov]
        r = _post(url, {"Authorization": f"Bearer {_chiave(env)}"},
                  {"model": mod, "max_tokens": 3000,
                   "messages": [{"role": "system", "content": sistema},
                                {"role": "user", "content": testo}]})
        return r["choices"][0]["message"]["content"] or ""
    raise RuntimeError(f"provider sconosciuto: {prov}")

def _finto(p, testo):
    """Risposte simulate per provare la logica senza spendere nulla."""
    if "VOTO" in testo:
        giro = int(re.search(r"GIRO (\d+)", testo).group(1))
        ok = giro >= 2 or p["nome"] != "DeepSeek"
        return json.dumps({"accordo": ok, "fattibilita": 6 + giro,
                           "obiezione": "" if ok else "costi iniziali sottostimati"})
    return f"Intervento simulato di {p['nome']}."

# ------------------------------------------------------------ PROMPT
def sistema_per(p):
    altri = ", ".join(x["nome"] for x in PARTECIPANTI if x is not p)
    return (f"Sei {p['nome']} e siedi a un tavolo di discussione con altre AI ({altri}). "
            "L'obiettivo comune NON è vincere la discussione ma trovare INSIEME la soluzione "
            f"più FATTIBILE. Valuta la fattibilità su: {CRITERI}. "
            "Sii concreto (numeri, passi, tempi). Se un'altra AI ha ragione, ammettilo; "
            "se sbaglia, dillo chiaramente e spiega perché. Non inventare dati, leggi o fonti: "
            "se un dato non è certo, scrivi che va verificato. Scrivi in italiano, max 250 parole.")

def blocco(interventi):
    return "\n\n".join(f"[{n}]: {t}" for n, t in interventi) or "(nessuno)"

def estrai_json(t):
    m = re.search(r"\{.*\}", t or "", re.S)
    try:
        return json.loads(m.group(0)) if m else None
    except json.JSONDecodeError:
        return None

# ------------------------------------------------------------ TAVOLO
def tavolo(titolo, domanda, giri_max=5, log=print):
    attivi = list(PARTECIPANTI)
    tema = f"TITOLO: {titolo}\nDOMANDA: {domanda}"

    def parla(p, testo):
        try:
            return chiedi(p, sistema_per(p), testo).strip()
        except Exception as e:
            log(f"   ({p['nome']} non disponibile: {e})")
            return None

    # 1. APERTURA: proposte indipendenti
    log("\n=== APERTURA: ogni AI propone la sua soluzione ===")
    ultimi = []
    for p in list(attivi):
        r = parla(p, f"{tema}\n\nProponi la TUA soluzione più fattibile, con passi concreti.")
        if r is None:
            attivi.remove(p); continue
        ultimi.append((p["nome"], r))
        log(f"\n--- {p['nome']} ---\n{r}")
    if len(attivi) < 2:
        log("\nSTOP: servono almeno 2 AI funzionanti al tavolo (controlla le chiavi).")
        return None

    proposta, obiezioni, storico = None, [], []
    for giro in range(1, giri_max + 1):
        # 2. DISCUSSIONE (dal giro 2 in poi si parte dalla proposta comune e dalle obiezioni)
        if giro > 1:
            log(f"\n=== GIRO {giro}: DISCUSSIONE sulle obiezioni ===")
            ultimi = []
            for p in list(attivi):
                ctx = (f"{tema}\n\nPROPOSTA COMUNE ATTUALE:\n{proposta}\n\n"
                       f"OBIEZIONI ANCORA APERTE:\n{blocco(obiezioni)}\n\n"
                       f"INTERVENTI GIÀ FATTI IN QUESTO GIRO:\n{blocco(ultimi)}\n\n"
                       "Rispondi alle obiezioni: cosa va cambiato nella proposta comune per "
                       "renderla accettabile a tutti e più fattibile? Proponi modifiche precise.")
                r = parla(p, ctx)
                if r:
                    ultimi.append((p["nome"], r)); log(f"\n--- {p['nome']} ---\n{r}")

        # 3. SINTESI a rotazione
        redattore = attivi[(giro - 1) % len(attivi)]
        log(f"\n=== GIRO {giro}: SINTESI (scrive {redattore['nome']}) ===")
        ctx = (f"{tema}\n\nPROPOSTA COMUNE PRECEDENTE:\n{proposta or '(nessuna)'}\n\n"
               f"INTERVENTI DEL GIRO:\n{blocco(ultimi)}\n\n"
               "Sei il redattore di questo giro. Scrivi UNA proposta comune che prenda il meglio "
               "di tutti gli interventi e risolva le obiezioni, scegliendo l'opzione più fattibile "
               "quando le AI non sono d'accordo. Struttura: obiettivo, passi numerati con tempi, "
               "costi stimati, rischi principali e come gestirli. Max 400 parole.")
        nuova = parla(redattore, ctx)
        if nuova:
            proposta = nuova
        log(proposta or "(nessuna proposta)")

        # 4. VOTO
        log(f"\n=== GIRO {giro}: VOTO ===")
        voti, obiezioni = [], []
        for p in attivi:
            ctx = (f"{tema}\n\nGIRO {giro} - VOTO sulla PROPOSTA COMUNE:\n{proposta}\n\n"
                   "Vota onestamente. Rispondi SOLO con JSON: "
                   '{"accordo": true/false, "fattibilita": <0-10>, '
                   '"obiezione": "cosa impedisce il tuo accordo, vuoto se sei d\'accordo"}')
            v = estrai_json(parla(p, ctx))
            if not v:
                continue
            voti.append((p["nome"], v))
            stato = "D'ACCORDO" if v.get("accordo") else "CONTRARIO"
            log(f"   {p['nome']:<9} {stato:<10} fattibilità {v.get('fattibilita')}/10  {v.get('obiezione','')}")
            if not v.get("accordo") and v.get("obiezione"):
                obiezioni.append((p["nome"], v["obiezione"]))
        media = sum(float(v.get("fattibilita", 0)) for _, v in voti) / max(len(voti), 1)
        storico.append({"giro": giro, "proposta": proposta, "media": media, "obiezioni": obiezioni})
        log(f"   Fattibilità media: {media:.1f}/10")

        if voti and all(v.get("accordo") for _, v in voti):
            log(f"\nCONSENSO RAGGIUNTO al giro {giro}: tutte le AI sono d'accordo.")
            return {"proposta": proposta, "media": media, "consenso": True,
                    "dissenso": [], "giri": giro}

    migliore = max(storico, key=lambda s: s["media"])
    log(f"\nSTOP: nessun consenso pieno in {giri_max} giri. Scelgo la proposta più fattibile "
        f"(giro {migliore['giro']}, {migliore['media']:.1f}/10).")
    return {"proposta": migliore["proposta"], "media": migliore["media"], "consenso": False,
            "dissenso": migliore["obiezioni"], "giri": giri_max}

# ------------------------------------------------------------ AVVIO
def main():
    ap = argparse.ArgumentParser(description="Tavolo di discussione tra AI")
    ap.add_argument("titolo", nargs="?")
    ap.add_argument("domanda", nargs="?")
    ap.add_argument("--giri", type=int, default=5)
    ap.add_argument("--test", action="store_true", help="AI simulate, nessun costo")
    a = ap.parse_args()
    titolo = a.titolo or input("Titolo della discussione: ").strip()
    domanda = a.domanda or input("Domanda: ").strip()
    if a.test:
        for p in PARTECIPANTI: p["provider"] = "finto"

    os.makedirs("risultati", exist_ok=True)
    slug = re.sub(r"[^a-z0-9]+", "-", titolo.lower()).strip("-")[:40] or "discussione"
    nome = f"risultati/{datetime.now():%Y%m%d_%H%M}_{slug}.md"
    def log(s):
        print(s, flush=True)
        with open(nome, "a") as f: f.write(s + "\n")

    log(f"# {titolo}\n\n**Domanda:** {domanda}\n\n**Al tavolo:** "
        + ", ".join(f"{p['nome']} ({p['modello']})" for p in PARTECIPANTI))
    esito = tavolo(titolo, domanda, a.giri, log)
    if esito:
        log("\n\n## SOLUZIONE FINALE"
            + (" (CONSENSO DI TUTTE LE AI)" if esito["consenso"] else " (MIGLIORE SENZA CONSENSO PIENO)")
            + f"\nFattibilità media: {esito['media']:.1f}/10 - giri: {esito['giri']}\n\n{esito['proposta']}")
        if esito["dissenso"]:
            log("\n### Dissenso residuo\n" + "\n".join(f"- {n}: {o}" for n, o in esito["dissenso"]))
    print(f"\nTrascrizione: {nome}")

if __name__ == "__main__":
    main()
