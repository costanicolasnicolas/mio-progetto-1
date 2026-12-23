"""Prepara la cartella modello dell'app: ONNX int8, tokenizer binario, stato del decoder, voci .vox (float16).
uso: crea_pacchetto.py <onnx_nuovi> <tokenizer.json> <bundle.json> <cartella_voci> <uscita> voce1 voce2 ..."""
import sys, json, struct, os, shutil, numpy as np, onnxruntime as rt
from onnxruntime.quantization import quantize_dynamic, QuantType
from safetensors.numpy import load_file
new, tokf, bundle, vdir, out, voices = *sys.argv[1:6], sys.argv[6:]
os.makedirs(out, exist_ok=True)
for n in ("lm_main", "lm_flow", "decoder"):
    if not os.path.exists(f"{new}/{n}.int8.onnx"):
        quantize_dynamic(f"{new}/{n}.onnx", f"{new}/{n}.int8.onnx", weight_type=QuantType.QInt8, op_types_to_quantize=["MatMul", "Gemm"], per_channel=True)
    shutil.copy(f"{new}/{n}.int8.onnx", f"{out}/{n}.onnx")
shutil.copy(f"{new}/text_conditioner.onnx", out)
vocab = json.load(open(tokf))["model"]["vocab"]
with open(f"{out}/tokenizer.bin", "wb") as f:                      # formato DataInputStream di Java
    f.write(struct.pack(">i", len(vocab)))
    for t, s in vocab: b = t.encode(); f.write(struct.pack(">H", len(b)) + b + struct.pack(">f", s))
types = {"tensor(float)": "float32", "tensor(int64)": "int64", "tensor(bool)": "bool"}
dec = rt.InferenceSession(f"{out}/decoder.onnx", providers=["CPUExecutionProvider"])
with open(f"{out}/decoder_state.txt", "w") as f:
    for g, m in zip(dec.get_inputs()[1:], json.load(open(bundle))["mimi_state_manifest"]):
        sh = [d if isinstance(d, int) else 0 for d in g.shape]
        f.write(f"{types[g.type]} {m['fill']} {'x'.join(map(str, sh)) or '-'}\n")
for v in voices:
    w = load_file(f"{vdir}/{v}.safetensors")
    k = int(w["transformer.layers.0.self_attn/offset"][0])
    with open(f"{out}/{v}.vox", "wb") as f:
        f.write(struct.pack(">ii", 6, k))
        for l in range(6):
            c = w[f"transformer.layers.{l}.self_attn/cache"][:, 0, :k]
            assert np.isfinite(c).all() and np.abs(c).max() < 65000 and int(w[f"transformer.layers.{l}.self_attn/pad"][0]) == 0
            f.write(c.astype("<f2").tobytes())
