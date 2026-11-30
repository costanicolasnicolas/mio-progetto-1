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
json.dump(s, open(path, "w"), indent=2)
PY
# 3) Banche dati MCP del catalogo (sezione H): TaxCompass, gratuito e in sola lettura.
#    Legal Data Hunter è un connettore claude.ai e non richiede installazione.
CL="$(command -v claude || echo /opt/node22/bin/claude)"
if [ -x "$CL" ] && ! "$CL" mcp get taxcompass >/dev/null 2>&1; then
  "$CL" mcp add --transport http --scope user taxcompass https://api.taxcompass.it/mcp >/dev/null 2>&1 || true
fi

echo "Collegio installato: agenti collegati da $REPO, hook globali attivi."
