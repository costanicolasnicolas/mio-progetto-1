#!/usr/bin/env python3
"""Hook PreToolUse su Bash: controlla i limiti di Firecrawl, last30days e Whisper.

- Firecrawl: legge i crediti dall'API; avviso alla soglia di avviso, blocco alla
  soglia di blocco (strumenti/limiti.json).
- last30days: resta sulle fonti gratuite; blocca se trova chiavi a pagamento.
- Whisper: gira in locale (nessun costo); avvisa se lo spazio su disco è poco.

Quando una soglia scatta, chiede a Claude di mandare una notifica push
(PushNotification) e scrive in stato/log_limiti.jsonl. Ogni avviso parte una
sola volta per periodo, per non ripetere la notifica a ogni chiamata.
Non blocca mai per errori propri: in caso di problemi lascia passare.
"""
import datetime
import json
import os
import re
import shutil
import sys

REPO = os.environ.get("CLAUDE_PROJECT_DIR") or os.path.abspath(
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
STRUMENTI = os.path.join(REPO, "strumenti")
STATO = os.path.expanduser("~/.cache/controllo_limiti.json")
LOG = os.path.join(REPO, "stato", "log_limiti.jsonl")
NOTIFICA = ("ISTRUZIONE PER CLAUDE: invia subito una notifica all'utente con lo strumento "
            "PushNotification (status proactive) con questo messaggio, poi riportalo in chat.")


def carica(path, vuoto):
    try:
        with open(path) as f:
            return json.load(f)
    except Exception:
        return vuoto


def gia_notificato(chiave):
    s = carica(STATO, {})
    if s.get(chiave):
        return True
    s[chiave] = datetime.datetime.now().isoformat(timespec="seconds")
    os.makedirs(os.path.dirname(STATO), exist_ok=True)
    with open(STATO, "w") as f:
        json.dump(s, f)
    return False


def registra(strumento, livello, msg):
    try:
        os.makedirs(os.path.dirname(LOG), exist_ok=True)
        with open(LOG, "a") as f:
            f.write(json.dumps({"ora": datetime.datetime.now().isoformat(timespec="seconds"),
                                "strumento": strumento, "livello": livello, "messaggio": msg},
                               ensure_ascii=False) + "\n")
    except Exception:
        pass


def esci(livello, strumento, msg, chiave):
    """livello: 'avviso' (lascia passare) o 'blocco' (nega la chiamata)."""
    registra(strumento, livello, msg)
    nuovo = not gia_notificato(chiave)
    testo = msg + (" " + NOTIFICA if nuovo else "")
    out = {"systemMessage": "Controllo limiti: " + msg, "hookSpecificOutput": {"hookEventName": "PreToolUse"}}
    if livello == "blocco":
        out["hookSpecificOutput"].update(permissionDecision="deny", permissionDecisionReason=testo)
    else:
        out["hookSpecificOutput"]["additionalContext"] = testo
    print(json.dumps(out, ensure_ascii=False))
    sys.exit(0)


def firecrawl(conf):
    sys.path.insert(0, STRUMENTI)
    import firecrawl as fc  # noqa: E402
    try:
        rimasti, piano, usata, inizio, _ = fc.crediti()
    except Exception:
        return  # chiave assente o API irraggiungibile: decide lo script stesso
    if usata is None:
        return
    periodo = inizio or datetime.date.today().strftime("%Y-%m")
    if usata >= conf["blocco_percentuale_usata"]:
        esci("blocco", "firecrawl",
             f"LIMITE RAGGIUNTO Firecrawl: usato il {usata}% dei crediti ({rimasti} rimasti su {piano}). "
             "Chiamate bloccate fino al nuovo periodo; per sbloccare alza la soglia in strumenti/limiti.json.",
             f"firecrawl-blocco-{periodo}")
    if usata >= conf["avviso_percentuale_usata"]:
        esci("avviso", "firecrawl",
             f"Firecrawl vicino al limite: usato il {usata}% dei crediti ({rimasti} rimasti su {piano}).",
             f"firecrawl-avviso-{periodo}")


def last30days(conf):
    if not conf.get("solo_fonti_gratuite", True):
        return
    trovate = [k for k in conf["chiavi_a_pagamento"] if os.environ.get(k)]
    env = os.path.expanduser("~/.config/last30days/.env")
    if os.path.exists(env):
        for riga in open(env, errors="ignore"):
            k, _, v = riga.strip().partition("=")
            if k in conf["chiavi_a_pagamento"] and v.strip():
                trovate.append(k)
    if trovate:
        esci("blocco", "last30days",
             f"last30days bloccato: trovate chiavi a pagamento ({', '.join(sorted(set(trovate)))}). "
             "Il limite impostato è 'solo fonti gratuite'; per usarle cambia solo_fonti_gratuite in strumenti/limiti.json.",
             "last30days-chiavi-" + ",".join(sorted(set(trovate))))


def whisper(conf):
    libero = shutil.disk_usage(os.path.expanduser("~")).free / 1e9
    if libero < conf["spazio_minimo_gb"]:
        esci("avviso", "whisper",
             f"Whisper: restano solo {libero:.1f} GB liberi (minimo {conf['spazio_minimo_gb']} GB). "
             "Libera spazio prima di trascrivere file lunghi.",
             f"whisper-disco-{datetime.date.today()}")


def main():
    try:
        evento = json.load(sys.stdin)
        cmd = (evento.get("tool_input") or {}).get("command") or ""
        conf = carica(os.path.join(STRUMENTI, "limiti.json"), {})
        if "firecrawl.py" in cmd and not re.search(r"firecrawl\.py\s+crediti", cmd):
            firecrawl(conf["firecrawl"])
        if "last30days.py" in cmd:
            last30days(conf["last30days"])
        if re.search(r"(^|[\s;&|/(])whisper\s", cmd):
            whisper(conf["whisper"])
    except SystemExit:
        raise
    except Exception:
        pass
    sys.exit(0)


if __name__ == "__main__":
    main()
