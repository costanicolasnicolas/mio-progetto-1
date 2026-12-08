#!/usr/bin/env python3
"""Firecrawl da riga di comando, con controllo dei crediti prima di ogni chiamata.

Uso:
  python3 strumenti/firecrawl.py crediti
  python3 strumenti/firecrawl.py scrape <url>
  python3 strumenti/firecrawl.py search "<domanda>" [--limit 5]

La chiave vera NON sta qui: la inserisce il proxy dell'ambiente (segreto di rete
per api.firecrawl.dev). Il valore sotto è solo un segnaposto.
Soglie in strumenti/limiti.json.
"""
import json
import os
import sys
import urllib.error
import urllib.request

API = "https://api.firecrawl.dev/v2"
CHIAVE = os.environ.get("FIRECRAWL_API_KEY", "fc-segnaposto-iniettato-dal-proxy")
LIMITI = os.path.join(os.path.dirname(os.path.abspath(__file__)), "limiti.json")


def _chiama(metodo, percorso, corpo=None, timeout=90):
    dati = json.dumps(corpo).encode() if corpo is not None else None
    req = urllib.request.Request(API + percorso, data=dati, method=metodo, headers={
        "Authorization": f"Bearer {CHIAVE}", "Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.load(r)


def crediti():
    """Restituisce (rimasti, del_piano, percentuale_usata) oppure solleva un errore."""
    d = _chiama("GET", "/team/credit-usage", timeout=20)["data"]
    rimasti, piano = d.get("remainingCredits"), d.get("planCredits") or 0
    usata = round(100 * (piano - rimasti) / piano, 1) if piano else None
    return rimasti, piano, usata, d.get("billingPeriodStart"), d.get("billingPeriodEnd")


def soglie():
    with open(LIMITI) as f:
        return json.load(f)["firecrawl"]


def main(argv):
    if len(argv) < 2 or argv[1] not in ("crediti", "scrape", "search"):
        print(__doc__)
        return 2
    cmd = argv[1]
    try:
        rimasti, piano, usata, inizio, fine = crediti()
    except urllib.error.HTTPError as e:
        print(f"Firecrawl: crediti non leggibili (HTTP {e.code}). "
              "Se è 401, la chiave non è ancora configurata nell'ambiente.", file=sys.stderr)
        return 1
    if cmd == "crediti":
        print(f"Crediti rimasti: {rimasti} su {piano} del piano "
              f"(usati {usata}%). Periodo: {inizio} - {fine}")
        return 0
    s = soglie()
    if usata is not None and usata >= s["blocco_percentuale_usata"]:
        print(f"BLOCCATO: Firecrawl ha usato il {usata}% dei crediti "
              f"(soglia {s['blocco_percentuale_usata']}%).", file=sys.stderr)
        return 3
    try:
        if cmd == "scrape":
            r = _chiama("POST", "/scrape", {"url": argv[2], "formats": ["markdown"],
                                             "onlyMainContent": True})
            print(r.get("data", {}).get("markdown") or json.dumps(r, ensure_ascii=False)[:4000])
        else:
            limite = int(argv[argv.index("--limit") + 1]) if "--limit" in argv else 5
            r = _chiama("POST", "/search", {"query": argv[2], "limit": limite})
            for v in r.get("data", {}).get("web", []):
                print(f"- {v.get('title')}\n  {v.get('url')}\n  {v.get('description')}")
    except urllib.error.HTTPError as e:
        print(f"Firecrawl: errore HTTP {e.code}: {e.read()[:500]!r}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
