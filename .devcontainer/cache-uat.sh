#!/usr/bin/env bash
set -euo pipefail
test "${CODESPACES:-}" = true && [[ "$ROOT" == "$HOME/.venuelookup-uat-us-v20" ]] || exit 1
if [ -s "$ROOT/cache-status" ]; then exit 0; fi
# Optional offline precompute, never a paid model. Missing packages leave honest keyword fallback.
PYTHON="${EMBED_PYTHON:-$(command -v python3.12 || command -v python3)}"
# Existing Codespace uses Python 3.11; select the pinned compatible NumPy wheel.
NUMPY_VERSION="$("$PYTHON" -c 'import sys; print("2.4.6" if sys.version_info < (3,12) else "2.5.5")')"
if "$PYTHON" -m venv "$ROOT/cache-venv" && "$ROOT/cache-venv/bin/pip" install --disable-pip-version-check onnxruntime==1.32.0 tokenizers==0.22.2 "numpy==$NUMPY_VERSION"; then
  if "$ROOT/cache-venv/bin/python" backend/ops/precompute_search_embeddings.py "$ROOT/model" --limit 200 --apply; then
    psql -X -v ON_ERROR_STOP=1 -c "DELETE FROM venue_search_embeddings e USING venues v WHERE e.venue_id=v.id AND v.country_code='US' AND v.city='Denver' AND v.state_code='CO' AND v.name LIKE 'Synthetic Denver Room %'"
    printf '%s\n' 'Boulder cached; Denver deliberately uncached' > "$ROOT/cache-status"
  fi
fi
if [ ! -s "$ROOT/cache-status" ]; then printf '%s\n' 'Cache unavailable: keyword fallback expected above 30 uncached candidates' > "$ROOT/cache-status"; fi
