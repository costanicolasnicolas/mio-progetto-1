#!/usr/bin/env python3
"""Radar dei segnali: raccoglie notizie da fonti pubbliche, le filtra per parole
chiave e produce un riepilogo giornaliero (file nel repository + Telegram).
Nessun token Claude: solo libreria standard di Python.

Variabili d'ambiente facoltative: TELEGRAM_BOT_TOKEN, TELEGRAM_CHAT_ID.
Uso: python3 segnali/raccogli.py [--prova] (--prova = non invia e non salva i visti)
"""
import json, os, re, sys, html, urllib.request, urllib.parse
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from email.utils import parsedate_to_datetime

BASE = os.path.dirname(os.path.abspath(__file__))
CFG = json.load(open(os.path.join(BASE, "config.json")))
VISTI = os.path.join(BASE, "visti.json")
ORA = datetime.now(timezone.utc)
UA = {"User-Agent": "Mozilla/5.0 (radar-segnali; +https://github.com)"}

def scarica(url):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read()

def pulisci(t, n=220):
    t = html.unescape(re.sub(r"<[^>]+>", " ", t or ""))
    t = re.sub(r"\s+", " ", t).strip()
    return t[:n] + ("..." if len(t) > n else "")

def data(s):
    if not s:
        return None
    s = s.strip()
    try:
        d = parsedate_to_datetime(s)
    except Exception:
        try:
            d = datetime.fromisoformat(s.replace("Z", "+00:00"))
        except Exception:
            return None
    return d if d.tzinfo else d.replace(tzinfo=timezone.utc)

def leggi_rss(raw):
    root = ET.fromstring(raw)
    voci = []
    for it in root.iter():
        tag = it.tag.split("}")[-1]
        if tag not in ("item", "entry"):
            continue
        campi = {c.tag.split("}")[-1]: c for c in it}
        titolo = (campi.get("title").text if campi.get("title") is not None else "") or ""
        link = ""
        if campi.get("link") is not None:
            link = campi["link"].text or campi["link"].get("href", "")
        quando = None
        for k in ("pubDate", "published", "updated", "date"):
            if campi.get(k) is not None:
                quando = data(campi[k].text); break
        testo = ""
        for k in ("description", "summary", "content"):
            if campi.get(k) is not None and campi[k].text:
                testo = campi[k].text; break
        voci.append({"titolo": pulisci(titolo, 200), "link": (link or "").strip(), "quando": quando,
                     "testo": pulisci(testo), "extra": 0})
    return voci

def leggi_hn(raw):
    voci = []
    for h in json.loads(raw).get("hits", []):
        link = h.get("url") or f"https://news.ycombinator.com/item?id={h.get('objectID')}"
        voci.append({"titolo": pulisci(h.get("title"), 200), "link": link, "quando": data(h.get("created_at")),
                     "testo": f"{h.get('points', 0)} punti, {h.get('num_comments', 0)} commenti su Hacker News",
                     "extra": min((h.get("points") or 0) / 150, 3)})
    return voci

def punteggio(v, peso):
    testo = (v["titolo"] + " " + v["testo"]).lower()
    trovate = [k for k in CFG["parole_chiave"] if k in testo]
    v["parole"] = trovate
    return peso + sum(CFG["parole_chiave"][k] for k in trovate) + v["extra"]

def chiave(v):
    return re.sub(r"[^a-z0-9]", "", v["titolo"].lower())[:80]

def main():
    prova = "--prova" in sys.argv
    visti = {}
    if os.path.exists(VISTI):
        visti = json.load(open(VISTI))
    limite = ORA - timedelta(hours=CFG["ore_finestra"])
    raccolte, errori = {"mondo": [], "italia": []}, []
    for f in CFG["fonti"]:
        try:
            raw = scarica(f["url"])
            voci = leggi_hn(raw) if f["tipo"] == "hn" else leggi_rss(raw)
        except Exception as e:
            errori.append(f"{f['nome']}: {type(e).__name__}")
            continue
        for v in voci:
            if not v["titolo"] or not v["link"]:
                continue
            if v["quando"] and v["quando"] < limite:
                continue
            if chiave(v) in visti:
                continue
            v["fonte"] = f["nome"]
            v["punti"] = punteggio(v, f["peso"])
            raccolte[f["area"]].append(v)
    scelte = {}
    for area, mx in (("mondo", CFG["max_mondo"]), ("italia", CFG["max_italia"])):
        uniche, viste_ora = [], set()
        for v in sorted(raccolte[area], key=lambda x: -x["punti"]):
            if chiave(v) in viste_ora or not v["parole"]:
                continue
            viste_ora.add(chiave(v)); uniche.append(v)
        scelte[area] = uniche[:mx]

    giorno = ORA.strftime("%Y-%m-%d")
    righe = [f"# Radar segnali — {giorno}", "",
             f"Fonti lette: {len(CFG['fonti']) - len(errori)}/{len(CFG['fonti'])}. "
             f"Notizie valutate: {len(raccolte['mondo']) + len(raccolte['italia'])}.", ""]
    for area, titolo in (("mondo", "Dal mondo (soprattutto USA)"), ("italia", "Italia: cosa c'è già")):
        righe += [f"## {titolo}", ""]
        if not scelte[area]:
            righe += ["Nessuna notizia sopra la soglia.", ""]
        for i, v in enumerate(scelte[area], 1):
            righe.append(f"{i}. **{v['titolo']}** — {v['fonte']}  ")
            righe.append(f"   {v['testo']}  ")
            righe.append(f"   Parole chiave: {', '.join(v['parole'])} · punteggio {v['punti']:.1f} · {v['link']}")
            righe.append("")
    if errori:
        righe += ["## Fonti non raggiunte oggi", ""] + [f"- {e}" for e in errori] + [""]
    righe += ["---", "Raccolta automatica senza AI: i titoli sono SEGNALI da verificare, non fatti (CLAUDE.md, Sez. 13.4).", ""]
    testo_md = "\n".join(righe)
    print(testo_md)
    if prova:
        return

    cartella = os.path.join(BASE, ORA.strftime("%Y"), ORA.strftime("%m"))
    os.makedirs(cartella, exist_ok=True)
    open(os.path.join(cartella, f"{giorno}.md"), "w").write(testo_md)
    soglia = (ORA - timedelta(days=30)).isoformat()
    visti = {k: t for k, t in visti.items() if t >= soglia}
    for area in scelte:
        for v in scelte[area]:
            visti[chiave(v)] = ORA.isoformat()
    json.dump(visti, open(VISTI, "w"), indent=0)

    tok, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
    if tok and chat:
        msg = [f"<b>Radar segnali {giorno}</b>"]
        for area, titolo in (("mondo", "Dal mondo"), ("italia", "Italia")):
            msg.append(f"\n<b>{titolo}</b>")
            for i, v in enumerate(scelte[area], 1):
                msg.append(f'{i}. <a href="{html.escape(v["link"])}">{html.escape(v["titolo"])}</a> <i>({html.escape(v["fonte"])})</i>')
        corpo = "\n".join(msg)[:4000]
        dati = urllib.parse.urlencode({"chat_id": chat, "text": corpo, "parse_mode": "HTML",
                                       "disable_web_page_preview": "true"}).encode()
        urllib.request.urlopen(urllib.request.Request(
            f"https://api.telegram.org/bot{tok}/sendMessage", data=dati), timeout=30)
        print("Telegram: inviato.")
    else:
        print("Telegram: non configurato (mancano TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID).")

if __name__ == "__main__":
    main()
