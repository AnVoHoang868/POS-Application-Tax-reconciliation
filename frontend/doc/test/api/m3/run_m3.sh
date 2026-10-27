#!/usr/bin/env bash
# Chay toan bo script API M3 trong container postax-backend; ket qua ghi vao results_m3_<ngay>.txt
cd "$(dirname "$0")"
OUT=results_m3_$(date +%Y%m%d).txt
cat m3_lib.py m3_api.py | docker exec -i postax-backend python - > "$OUT" 2>&1
grep -c "" "$OUT"
