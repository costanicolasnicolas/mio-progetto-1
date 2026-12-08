#!/usr/bin/env bash
# Rende il Collegio attivo in ogni sessione, anche quando parte da una cartella
# diversa da questo repository (es. /home/user con più repository collegati).
# 1) Agenti: collegamenti (non copie) da ~/.claude/agents ai file del repository,
#    così esiste una sola versione di ogni agente.
# 2) Hook: registrati in ~/.claude/settings.json tramite un wrapper che punta a
#    questo repository e non si attiva quando la sessione è già dentro il repository
#    (lì valgono gli hook di .claude/settings.json: niente doppioni).
# Idempotente: si può eseguire più volte.
set -u
REPO="$(cd "$(dirname "$0")/../.." && pwd)"
mkdir -p "$HOME/.claude/agents" "$HOME/.claude/hooks"

for f in "$REPO"/.claude/agents/*.md; do
  ln -sfn "$f" "$HOME/.claude/agents/$(basename "$f")"
done

W="$HOME/.claude/hooks/collegio-hook.sh"
cat > "$W" <<WRAP
#!/usr/bin/env bash
REPO="$REPO"
cur="\$(cd "\${CLAUDE_PROJECT_DIR:-/nonexistent}" 2>/dev/null && pwd)"
[ "\$cur" = "\$REPO" ] && exit 0
export CLAUDE_PROJECT_DIR="\$REPO"
exec "\$@"
WRAP
chmod +x "$W"

python3 - "$HOME/.claude/settings.json" "$W" "$REPO" <<'PY'
import json, os, sys
path, w, repo = sys.argv[1:4]
s = json.load(open(path)) if os.path.exists(path) else {}
h = s.setdefault("hooks", {})
def entry(cmd, matcher=None):
    e = {"hooks": [{"type": "command", "command": cmd}]}
    if matcher: e["matcher"] = matcher
    return e
voci = {
    "SubagentStart": [entry(f'"{w}" "{repo}/.claude/hooks/log_subagent.sh"')],
    "SubagentStop": [entry(f'"{w}" "{repo}/.claude/hooks/log_subagent.sh"')],
    "PreToolUse": [entry(f'"{w}" python3 "{repo}/.claude/hooks/domain_allowlist.py"', "WebFetch")],
    "PostToolUseFailure": [entry(f'"{w}" "{repo}/.claude/hooks/log_fetch_failure.sh"', "WebFetch|WebSearch")],
}
for ev, nuove in voci.items():
    vecchie = [e for e in h.get(ev, []) if "collegio-hook.sh" not in json.dumps(e)]
    h[ev] = vecchie + nuove
# Finestra di contesto a 1M token (scelta dell'utente, 05/12/2026): il valore
# predefinito "auto" compatta a ~367k anche sui modelli con 1M nativo.
s["autoCompactWindow"] = 1000000
s.setdefault("modelSettings", {}).setdefault("claude-opus-5-5", {})["autoCompactWindow"] = 1000000
json.dump(s, open(path, "w"), indent=2)
PY
# 3) Banche dati MCP del catalogo (sezione H): TaxCompass, gratuito e in sola lettura.
#    Legal Data Hunter è un connettore claude.ai e non richiede installazione.
CL="$(command -v claude || echo /opt/node22/bin/claude)"
if [ -x "$CL" ] && ! "$CL" mcp get taxcompass >/dev/null 2>&1; then
  "$CL" mcp add --transport http --scope user taxcompass https://api.taxcompass.it/mcp >/dev/null 2>&1 || true
fi

# 4) Graphify (https://github.com/Graphify-Labs/graphify): skill /graphify globale.
#    Pacchetto PyPI ufficiale "graphifyy" (doppia y). Solo la skill e una riga nel
#    CLAUDE.md globale: NON si esegue "graphify claude install" in questo repository
#    (scriverebbe nel CLAUDE.md del Collegio e aggiungerebbe un hook su Glob/Grep).
command -v graphify >/dev/null 2>&1 || pip install -q graphifyy >/dev/null 2>&1 || true
command -v graphify >/dev/null 2>&1 && (cd /tmp && graphify install --platform claude >/dev/null 2>&1) || true

# 5) Skill /riprendi: ritrova le discussioni delle sessioni precedenti.
#    Collegamento al repository (una sola versione) + regola nel CLAUDE.md globale.
mkdir -p "$HOME/.claude/skills"
ln -sfn "$REPO/.claude/skills/riprendi" "$HOME/.claude/skills/riprendi"
# Il blocco si toglie e si riscrive a ogni esecuzione (graphify install riscrive
# il file e può alterare i marcatori): così resta sempre una sola copia.
python3 - "$HOME/.claude/CLAUDE.md" <<'PY'
import os, re, sys
p = sys.argv[1]
t = open(p).read() if os.path.exists(p) else ""
t = re.sub(r"\n*(<!-- BEGIN riprendi -->\n)?# Memoria tra sessioni\n.*?<!-- END riprendi -->\n?", "\n", t, flags=re.S)
t = t.replace("<!-- BEGIN riprendi -->", "").rstrip() + "\n"
t += """
<!-- BEGIN riprendi -->
# Memoria tra sessioni
Quando l'utente chiede di riprendere un argomento di una sessione precedente
("riprendiamo da...", "ti ricordi...", "dove eravamo rimasti su..."), usa SUBITO
la skill riprendi (~/.claude/skills/riprendi/SKILL.md): cerca la sessione con
list_sessions, leggila con list_events, riassumi e continua da lì.

# Forma delle risposte (regola dell'utente, 08/12/2026)
Prevale sulle preferenze di claude.ai: tabella iniziale, poi sintesi di massimo
100 parole. MAI lo schema decisionale finale ("Schema: cosa ti conviene fare",
vantaggi/svantaggi per opzione), in nessuna risposta e in nessuna sessione.
<!-- END riprendi -->
"""
open(p, "w").write(t.lstrip("\n"))
PY

echo "Collegio installato: agenti collegati da $REPO, hook globali attivi."
