B=http://localhost:8002/api/v1
OUT="$TMPDIR/qa/out.json"
req() { # METHOD PATH TOKEN BODY
  local m=$1 p=$2 t=$3 d=$4
  local args=(-s -o "$OUT" -w "%{http_code}" -X "$m" "$B$p" -H "Content-Type: application/json")
  [ -n "$t" ] && args+=(-H "Authorization: Bearer $t")
  [ -n "$d" ] && args+=(-d "$d")
  CODE=$(curl "${args[@]}")
  BODY_OUT=$(cat "$OUT")
}
ecode() { echo "$BODY_OUT" | grep -o '"code": *"[A-Z_]*"' | head -1 | sed 's/.*"\([A-Z_]*\)"$/\1/'; }
# first occurrence of a top-level-ish string field
jget() { echo "$BODY_OUT" | grep -o "\"$1\": *\"[^\"]*\"" | head -1 | sed 's/.*: *"\([^"]*\)"$/\1/'; }
check() { # ID EXPECTED_HTTP EXPECTED_CODE(or empty) NOTE
  local ec; ec=$(ecode); [ -z "$ec" ] && ec=OK
  if [ "$CODE" = "$2" ] && { [ -z "$3" ] || [ "$ec" = "$3" ]; }; then echo "PASS $1 http=$CODE code=$ec $4"; else echo "FAIL $1 expected=$2/${3:-*} got=$CODE/$ec $4"; fi
}
