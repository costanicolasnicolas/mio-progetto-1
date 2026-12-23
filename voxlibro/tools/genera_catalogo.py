"""Scrive engine/ModelData.kt con dimensioni e SHA-256 reali. uso: genera_catalogo.py <cartella pocket> <cartella supertonic> <uscita.kt>"""
import sys, os, hashlib
pk, st, out = sys.argv[1:4]
sha = lambda p: hashlib.sha256(open(p, "rb").read()).hexdigest()
REV = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
f = lambda d, n, src=None, url=None: f'                ModelFile("{n}", {os.path.getsize(f"{d}/{src or n}")}L, "{sha(f"{d}/{src or n}")}"' + (f', "{url}"' if url else "") + "),"
P = [
 ("stuart_bell", "Stefano", 0, "Narrativa", "La più naturale nei confronti alla cieca. Timbro maschile medio, ritmo da narratore.", "CC0 (Voice-Zero)", 13.7),
 ("caro_davy", "Carola", 1, "Narrativa", "La migliore voce femminile. Timbro medio-basso, lettura distesa.", "CC0 (Voice-Zero)", 12.9),
 ("alba", "Alberto", 0, "Narrativa", "Voce maschile rilassata, la più precisa nella pronuncia.", "CC BY 4.0 (Alba MacKenna)", 13.7),
 ("giovanni", "Giovanni", 0, "Madrelingua", "L'unica ricavata da un parlante italiano.", "CC0 (Common Voice)", 12.6),
 ("charles", "Carlo", 0, "Profonda", "Maschile, la più grave del catalogo.", "CC BY 4.0 (VCTK)", 12.8),
 ("michael", "Michele", 0, "Profonda", "Maschile grave, ritmo regolare.", "CC BY 4.0 (VCTK)", 13.2),
 ("azelma", "Adele", 1, "Chiara", "Femminile, timbro alto e nitido.", "CC BY 4.0 (VCTK)", 13.0),
 ("vera", "Vera", 1, "Chiara", "Femminile, tono sobrio.", "CC BY 4.0 (VCTK)", 13.6),
 ("anna", "Anna", 1, "Chiara", "Femminile, intonazione regolare.", "CC BY 4.0 (VCTK)", 13.6),
 ("jane", "Gianna", 1, "Chiara", "Femminile, lettura pacata.", "CC BY 4.0 (VCTK)", 12.6),
]
S = [(0, "Sara", 1, "Femminile, timbro pulito a 44 kHz."), (2, "Elena", 1, "Femminile, lettura scorrevole."), (6, "Marco", 0, "Maschile grave. Può sbagliare alcune pronunce.")]
o = ["package it.voxlibro.app.engine", "", "// Generato da tools/genera_catalogo.py: non modificare a mano.", "internal object ModelData {", "    val packs = listOf(",
 '        ModelPack("pocket-it", 1, "Narratore", EngineKind.POCKET, "Alta qualità. Pocket TTS italiano, 24 kHz.", "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/",', '            "Pocket TTS di Kyutai (pesi ufficiali 2026), grafi ONNX di KevinAHM. Convertito e compresso in int8 per VoxLibro.", listOf(']
o += [f(pk, n) for n in sorted(os.listdir(pk))]
o += ["            )),", '        ModelPack("supertonic-3", 1, "Veloce", EngineKind.SUPERTONIC, "Più rapido, per telefoni meno potenti. Supertonic 3, 44 kHz.", "OpenRAIL-M", "https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE",', '            "Supertonic 3 di Supertone Inc., conversione int8 di k2-fsa. Uso soggetto alle restrizioni dell\'allegato A della licenza.", listOf(']
for n in ("duration_predictor", "text_encoder", "vector_estimator", "vocoder"): o.append(f(st, n + ".onnx", n + ".int8.onnx", REV + n + ".int8.onnx"))
for n in ("unicode_indexer.bin", "voice.bin"): o.append(f(st, n, None, REV + n))
o += ["            )),", "    )", "", "    val voices = listOf("]
for i, n, g, t, d, l, c in P: o.append(f'        Voice("pk-{i}", "{n}", {"true" if g else "false"}, listOf("{"Femminile" if g else "Maschile"}", "{t}"), "{d}", "pocket-it", "{l}", file = "{i}", charsPerSecond = {c}),')
for i, n, g, d in S: o.append(f'        Voice("st-{i}", "{n}", {"true" if g else "false"}, listOf("{"Femminile" if g else "Maschile"}", "Veloce"), "{d}", "supertonic-3", "OpenRAIL-M", speaker = {i}, charsPerSecond = 13.8),')
o += ["    )", "}", ""]
open(out, "w").write("\n".join(o))
