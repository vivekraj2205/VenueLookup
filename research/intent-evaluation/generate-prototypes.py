"""Generate only public taxonomy embeddings using the pinned offline model.
Run after staging semantic assets; no customer text or network at inference.
"""
import sys, json, hashlib, base64
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'backend/ops'))
from precompute_search_embeddings import make_embedder, quantize, MODEL_KEY

classes = json.loads((Path(__file__).parent / 'event-prototypes.json').read_text())
embed = make_embedder(Path(sys.argv[1]))
items = []
for label, examples in classes.items():
    for text in examples:
        items.append({'label': label, 'text': text, 'embedding': {
            'model': MODEL_KEY, 'textSha256': hashlib.sha256(text.encode()).hexdigest(),
            'vector': base64.b64encode(quantize(embed(text))).decode()}})
result = ROOT / 'src/business/event-prototypes.json'
result.write_text(json.dumps(items, indent=2)+'\n')
print(len(items), 'static prototypes generated')
