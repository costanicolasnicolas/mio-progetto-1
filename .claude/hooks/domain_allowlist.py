#!/usr/bin/env python3
"""PreToolUse hook per WebFetch: consente solo i domini del catalogo fonti (docs/catalogo-fonti.md; regole in CLAUDE.md, Sez. 3).

Per aggiungere un dominio, inserirlo in ALLOWED (vale anche per i sottodomini).
"""
import json
import sys
from urllib.parse import urlparse

ALLOWED = {
    # Istituzioni italiane
    "normattiva.it", "gazzettaufficiale.it", "cortedicassazione.it", "italgiure.giustizia.it",
    "giustizia.it", "cortecostituzionale.it", "agenziaentrate.gov.it", "finanze.gov.it",
    "giustiziatributaria.gov.it", "mef.gov.it", "rgs.mef.gov.it", "revisionelegale.mef.gov.it",
    "consob.it", "bancaditalia.it", "registroimprese.it", "infocamere.it", "parlamento.it",
    "camera.it", "senato.it", "notariato.it", "consiglionazionaleforense.it", "commercialisti.it",
    "odcec.mi.it", "fondazioneoic.eu", "assonime.it", "governo.it", "dfp.gov.it",
    # UE e internazionali
    "eur-lex.europa.eu", "europa.eu", "curia.europa.eu", "hudoc.echr.coe.int", "echr.coe.int",
    "oecd.org", "ifrs.org", "ibfd.org", "legilux.public.lu", "public.lu", "cc.lu", "lbr.lu",
    "legislation.gov.uk", "bailii.org",
    # Dottrina, stampa e studi professionali (non ufficiali)
    "diritto.it", "ilsole24ore.com", "latribuna.it", "sistemapenale.it", "aptus.ai",
    "deloitte.com", "taxsummaries.pwc.com", "ogier.com", "philippoulaw.com", "costituzionesocieta.it",
    "onelegale.wolterskluwer.it", "dejure.it", "taxnews.bloombergtax.com", "thomsonreuters.com",
    # Area Innovazione e Mercato (Sez. 13 CLAUDE.md): dati, tecnologia, stampa, community
    "istat.it", "unioncamere.gov.it", "camcom.it", "mimit.gov.it", "agid.gov.it", "garanteprivacy.it",
    "sec.gov", "arxiv.org", "github.com", "huggingface.co", "anthropic.com", "openai.com",
    "openrouter.ai", "ycombinator.com", "producthunt.com", "techcrunch.com", "reuters.com",
    "bloomberg.com", "ft.com", "wired.it", "corriere.it", "milanofinanza.it", "t.me",
    # Community (solo supporto, mai fonte di diritto)
    "fiscoetasse.com", "commercialistatelematico.com", "reddit.com", "linkedin.com", "taxdome.com",
}


def allowed(host: str) -> bool:
    host = host.lower().rstrip(".")
    if host.startswith("www."):
        host = host[4:]
    return any(host == d or host.endswith("." + d) for d in ALLOWED)


# Scelta dell'utente (02/12/2026): il catalogo indica una PRIORITÀ, non un confine.
# L'hook non blocca mai: qualunque link si apre. Solo per gli specialisti delle materie
# giuridiche ed economiche, se il dominio è fuori catalogo, aggiunge un promemoria:
# preferire le fonti del catalogo e marcare questa come non ufficiale.
AGENTI_CON_PRIORITA = {
    "friday-avvocato-notaio", "edith-fiscalista", "karen-economista",
    "vision-revisore", "ultron-giudice",
}


def main() -> None:
    try:
        data = json.load(sys.stdin)
    except Exception:
        sys.exit(0)  # input non leggibile: non bloccare
    if data.get("agent_type") not in AGENTI_CON_PRIORITA:
        sys.exit(0)
    url = (data.get("tool_input") or {}).get("url", "")
    host = urlparse(url).hostname or ""
    if not host or allowed(host):
        sys.exit(0)
    print(json.dumps({
        "hookSpecificOutput": {
            "hookEventName": "PreToolUse",
            "additionalContext": (
                f"Dominio '{host}' fuori dal catalogo fonti (docs/catalogo-fonti.md, CLAUDE.md Sez. 3): "
                "lettura consentita, ma per le materie giuridiche ed economiche dai priorità alle fonti "
                "del catalogo e marca questa come fonte non ufficiale."
            ),
        }
    }))
    sys.exit(0)


if __name__ == "__main__":
    main()
