#!/usr/bin/env python3
"""Estrae dal risultato di list_events (salvato su file) solo i messaggi leggibili:
testo scritto dall'utente e testo delle risposte di Claude. Scarta risultati dei tool,
messaggi dei subagenti ed eventi tecnici. Uso: python3 -I estrai.py <file> [max_caratteri]"""
import json, sys

def carica(path):
    t = open(path, encoding="utf-8").read()
    i, j = t.find("{"), t.rfind("}")
    d = json.loads(t[i:j + 1])
    return d.get("ccr", d).get("data", [])

SCARTA = ("<system-reminder>", "<task-notification>", "Another Claude session sent a message",
          "<local-command", "<command-name>", "[Request interrupted")

def testi(content):
    if isinstance(content, str):
        return [content]
    out = []
    for b in content or []:
        if isinstance(b, dict) and b.get("type") == "text":
            out.append(b.get("text", ""))
    return out

def main():
    path = sys.argv[1]
    lim = int(sys.argv[2]) if len(sys.argv) > 2 else 1500
    for ev in carica(path):
        for ruolo in ("user", "assistant"):
            e = ev.get(ruolo)
            if not isinstance(e, dict):
                continue
            inner = e.get("internal_anthropic_catchall", e)
            if inner.get("parent_tool_use_id") or inner.get("agent_id"):
                continue  # messaggi dei subagenti
            msg = inner.get("message", {})
            for t in testi(msg.get("content")):
                t = t.strip()
                if t and not t.startswith(SCARTA):
                    print(f"[{ev.get('created_at','')[:16]}] {ruolo.upper()}: {t[:lim]}\n")

if __name__ == "__main__":
    main()
