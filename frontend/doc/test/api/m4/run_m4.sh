#!/usr/bin/env bash
# Chay script API M4 trong container postax-backend; ket qua ghi vao results_m4_<ngay>.txt
cd "$(dirname "$0")"
OUT=results_m4_$(date +%Y%m%d).txt
cat m4_lib.py m4_api.py | docker exec -i postax-backend python - > "$OUT" 2>&1
grep -c "" "$OUT"
