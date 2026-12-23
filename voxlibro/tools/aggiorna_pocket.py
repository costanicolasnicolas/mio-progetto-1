"""Costruisce i file ONNX di Pocket TTS (italiano) con i pesi ufficiali Kyutai aggiornati.

I grafi vengono dall'export CC-BY 4.0 di KevinAHM (aprile 2026); i pesi da kyutai/pocket-tts-without-voice-cloning.
Ogni iniziatore viene sostituito; se anche uno solo non trova il corrispondente lo script si ferma.
"""
import re, sys, numpy as np, onnx
from onnx import numpy_helper as nh
from safetensors.numpy import load_file

src, weights, out, cache = sys.argv[1], load_file(sys.argv[2]), sys.argv[3], int(sys.argv[4])

DIFF = []

def transplant(name, prefix):
    m = onnx.load(f"{src}/{name}.onnx"); g = m.graph
    use = {}
    for n in g.node:
        for x in n.input: use.setdefault(x, []).append(n)
    ok, kept = 0, []
    for ini in g.initializer:
        old = nh.to_array(ini)
        if old.dtype.kind != "f": continue
        new = None
        for k in (ini.name, prefix + ini.name, "flow_lm." + ini.name):
            if k in weights: new = weights[k]; break
        if new is None:
            for n in use.get(ini.name, []):           # pesi Linear anonimi: li identifica il nome del nodo
                p = re.sub(r"/(MatMul|Gemm).*$", "", n.name).strip("/").replace("/", ".")
                parts = []
                for q in p.split("."):
                    if not parts or parts[-1] != q or q.isdigit(): parts.append(q)
                cand = ".".join(parts)
                for k in weights:
                    if k.endswith(".weight") and (k[:-7] == cand or k[:-7].endswith("." + cand) or cand.endswith(k[:-7])) and weights[k].ndim == 2:
                        w = weights[k]
                        if w.T.shape == old.shape and n.op_type == "MatMul": new = w.T
                        elif w.shape == old.shape: new = w
        if new is None:                                # costanti fuse dall'export
            node = use[ini.name][0].name
            t = re.search(r"time_embed\.(\d)/mlp/mlp\.3/", node); c = re.search(r"decoder/model\.(\d+)/Sub", node)
            if t: new = weights[f"flow_lm.flow_net.time_embed.{t[1]}.mlp.3.alpha"]
            elif c: new = weights[f"mimi.decoder.model.{c[1]}.convtr.bias"]
            elif old.shape == (128,): new = weights["flow_lm.flow_net.time_embed.0.freqs"]
        if new is None: kept.append((ini.name, old.shape, [n.name for n in use.get(ini.name, [])][:1])); continue
        assert new.size == old.size, (ini.name, new.shape, old.shape)
        DIFF.append((float(np.abs(new.reshape(old.shape) - old).max()), ini.name))
        ini.CopyFrom(nh.from_array(np.ascontiguousarray(new.reshape(old.shape)).astype(old.dtype), ini.name)); ok += 1
    print(name, "sostituiti", ok, "| invariati", kept)
    print("   variazione massima", max(DIFF)); DIFF.clear()
    if kept: sys.exit("pesi non aggiornati")
    return m

m = transplant("flow_lm_main", "")
for v in list(m.graph.input) + list(m.graph.output):       # cache KV più corta: meno RAM e meno copie
    d = v.type.tensor_type.shape.dim
    if len(d) == 5 and d[2].dim_value == 1000: d[2].dim_value = cache
del m.graph.value_info[:]
onnx.save(m, f"{out}/lm_main.onnx")
onnx.save(transplant("flow_lm_flow", ""), f"{out}/lm_flow.onnx")
onnx.save(transplant("mimi_decoder", ""), f"{out}/decoder.onnx")
onnx.save(transplant("text_conditioner", ""), f"{out}/text_conditioner.onnx")
