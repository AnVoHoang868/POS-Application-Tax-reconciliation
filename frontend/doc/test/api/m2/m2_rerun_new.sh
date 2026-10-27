#!/usr/bin/env bash
# QA M2 black-box API checks against http://localhost:8002/api/v1
# Ghi kết quả vào RES; mỗi dòng: ID|PASS/FAIL/OBS|HTTP|mô tả|trích body
S=/c/Users/KETOAN-PC/AppData/Local/Temp/claude/C--Users-KETOAN-PC-AndroidStudioProjects-POS-Application-Tax-reconciliation/1d62fb15-ded5-4729-9cb3-50dca0e74ebb/scratchpad
RES="$S/m2_rerun_new_results.txt"
: > "$RES"
B=http://localhost:8002/api/v1
TS=$(date +%s)
A=$(cat "$S/rr_admin.tok"); M=$(cat "$S/rr_mgr.tok"); ST=$(cat "$S/rr_stfnf.tok"); U=$(cat "$S/rr_stfuq.tok")
IDS="$S/m2_new_ids_$TS.env"

CODE=""; BODY=""
req(){ # method path token [json]
  local m=$1 p=$2 t=$3 d=$4 out
  if [ -n "$d" ]; then
    out=$(curl -s -w '\n%{http_code}' -X "$m" "$B$p" -H "Authorization: Bearer $t" -H 'Content-Type: application/json' --data-binary "$d")
  else
    out=$(curl -s -w '\n%{http_code}' -X "$m" "$B$p" -H "Authorization: Bearer $t")
  fi
  CODE=$(printf '%s' "$out" | tail -n1); BODY=$(printf '%s' "$out" | sed '$d')
}
anon(){ local out; out=$(curl -s -w '\n%{http_code}' -X "$1" "$B$2"); CODE=$(printf '%s' "$out" | tail -n1); BODY=$(printf '%s' "$out" | sed '$d'); }
jf(){ printf '%s' "$BODY" | grep -o "\"$1\": *\"[^\"]*\"" | head -1 | sed -E 's/.*: *"([^"]*)"/\1/'; }
jn(){ printf '%s' "$BODY" | grep -o "\"$1\": *[0-9.-]*" | head -1 | sed -E 's/.*: *//'; }
ec(){ printf '%s' "$BODY" | grep -o '"error": *{[^}]*}' | head -1 | grep -o '"code": *"[^"]*"' | sed -E 's/.*"([A-Z_]+)"$/\1/' ; }
has(){ printf '%s' "$BODY" | grep -q "$1"; }
rec(){ # id result-kind desc
  echo "$1|$2|$CODE|$3|$(printf '%s' "$BODY" | tr '\n' ' ' | head -c 160)" >> "$RES"
}
# chk ID EXPECT_HTTP EXPECT_ERRCODE(optional) desc
chk(){
  local id=$1 eh=$2 ecode=$3 desc=$4 res=PASS
  [ "$CODE" = "$eh" ] || res=FAIL
  if [ -n "$ecode" ]; then
    local got; got=$(ec)
    [ "$got" = "$ecode" ] || res=FAIL
  fi
  rec "$id" "$res" "$desc"
}
# chkx ID DESCRIPTION CONDITION_COMMAND_RESULT (0 = pass)
chkx(){ local id=$1 desc=$2 cond=$3; if [ "$cond" = "0" ]; then rec "$id" PASS "$desc"; else rec "$id" FAIL "$desc"; fi; }
obs(){ rec "$1" OBS "$2"; }

uuid7(){
  local h; h=$(printf '%012x' "$(date +%s%3N)")
  printf '%s-%s-7%03x-%x%03x-%04x%04x%04x' "${h:0:8}" "${h:8:4}" $((RANDOM & 0xfff)) $((8 + RANDOM % 4)) $((RANDOM & 0xfff)) $RANDOM $RANDOM $RANDOM
}

echo "== SETUP =="
UQ_ID=$(grep '^stfuq=' "$S/rr_users.env" | cut -d= -f2); NF_ID=$(grep '^stfnf=' "$S/rr_users.env" | cut -d= -f2)
RTS=$(cat "$S/rr_ts")
tokof(){ printf '%s' "$BODY" | grep -o '"access_token": *"[^"]*"' | head -1 | sed -E 's/.*"([^"]+)"$/\1/'; }
relogin(){ req POST /auth/login "" "{\"email\":\"qa-test-rr-$1-$RTS@example.com\",\"password\":\"QaRerun2026Bb\"}"; tokof; }
req POST /auth/register-store "" "{\"store_name\":\"QA RR Cua hang C $TS\",\"admin_name\":\"QA RR Admin C\",\"email\":\"qa-test-rr-storec-$TS@example.com\",\"password\":\"QaCheckC2026\"}"
CT=$(tokof); echo "storeC HTTP=$CODE"
req POST /suppliers "$A" "{\"name\":\"QA RR NCC $TS\"}"; SUP=$(jf id)
mk(){ req POST /products "$1" "$2"; P=$(jf id); PC=$CODE; }

# ============ B-01: gia nhap, gia von, lo, so kho theo co product.write
mk "$A" "{\"name\":\"RR gia von $TS\",\"sku\":\"RR$TS-COST\",\"barcode\":\"RR${TS}COST\",\"selling_price\":150000,\"purchase_price\":100000,\"track_expiry\":true}"; PB=$P
rid=$(uuid7); req POST /import-receipts "$A" "{\"id\":\"$rid\",\"supplier_id\":\"$SUP\",\"lines\":[{\"product_id\":\"$PB\",\"quantity\":4,\"unit_price\":100000,\"batch_code\":\"RRL1\",\"expiry_date\":\"2027-06-01\"}],\"paid_amount\":0}"; echo "receipt HTTP=$CODE"
mk "$A" "{\"name\":\"RR combo $TS\",\"sku\":\"RR$TS-CMB\",\"product_type\":\"COMBO\",\"selling_price\":300000}"; PCB=$P
req PUT /products/$PCB/combo "$A" "{\"components\":[{\"product_id\":\"$PB\",\"quantity\":1}]}"; echo "combo HTTP=$CODE"
for who in A:ADMIN M:MANAGER U:STAFF-co-co ST:STAFF-khong-co; do
  v=${who%%:*}; n=${who##*:}; tok=${!v}
  if [ "$v" = ST ]; then want=hidden; else want=shown; fi
  for ep in "/products/$PB" "/products/$PCB" "/products?q=RR$TS" "/products/by-barcode/RR${TS}COST" "/products/barcode/RR${TS}COST"; do
    req GET "$ep" "$tok"
    if [ "$CODE" != 200 ]; then rec "B01-$v" FAIL "$n GET $ep HTTP $CODE"; continue; fi
    pp=0; ac=0; has '"purchase_price"' && pp=1; has '"average_cost"' && ac=1
    if [ $want = shown ] && [ $pp = 1 ] && [ $ac = 1 ]; then rec "B01-$v" PASS "$n thay purchase_price+average_cost tai $ep"
    elif [ $want = hidden ] && [ $pp = 0 ] && [ $ac = 0 ]; then rec "B01-$v" PASS "$n khong co purchase_price/average_cost tai $ep"
    else rec "B01-$v" FAIL "$n $ep pp=$pp ac=$ac (ky vong $want)"; fi
  done
  req GET "/sync/catalog" "$tok"; if has '"purchase_price"\|"average_cost"'; then rec "B01-$v-sync" FAIL "$n sync chua gia nhap/gia von"; else rec "B01-$v-sync" PASS "$n sync khong chua gia nhap/gia von"; fi
  req GET "/products/$PB/batches" "$tok"; if [ $want = shown ]; then chk "B01-$v-batches" 200 "" "$n xem lo"; else chk "B01-$v-batches" 403 PERMISSION_DENIED "$n xem lo"; fi
  req GET "/products/$PB/stock-movements" "$tok"; if [ $want = shown ]; then chk "B01-$v-ledger" 200 "" "$n xem so kho"; else chk "B01-$v-ledger" 403 PERMISSION_DENIED "$n xem so kho"; fi
done
anon GET "/products/$PB/batches"; chk B01-anon-batches 401 "" "khong token xem lo"
anon GET "/products/$PB/stock-movements"; chk B01-anon-ledger 401 "" "khong token xem so kho"
req GET "/products/$PB/batches" "$CT"; chk B01-iso-batches 404 NOT_FOUND "store C xem lo cua store A (ADMIN-C co co)"
req GET "/products/$PB/stock-movements" "$CT"; chk B01-iso-ledger 404 NOT_FOUND "store C xem so kho store A"
# cap / thu co cho STAFF khong co bang PATCH /users/{id}
NF1=$(relogin stfnf)
tv0=$(printf '%s' "$NF1" | cut -d. -f2 | base64 -d 2>/dev/null | grep -o '"tv":[0-9]*')
req GET /products/$PB/stock-movements "$NF1"; chk B01-T0 403 PERMISSION_DENIED "STAFF chua co: so kho 403 ($tv0)"
req PATCH /users/$NF_ID "$A" '{"permissions":{"grant":["product.write"],"revoke":[]}}'; chk B01-GRANT 200 "" "ADMIN cap product.write cho STAFF"
req GET /products/$PB/stock-movements "$NF1"; rec B01-T1-oldtoken OBS "sau khi cap co, token cu: so kho HTTP $CODE"
req GET /products/$PB "$NF1"; if has '"average_cost"'; then rec B01-T1b OBS "sau khi cap, token cu thay gia von"; else rec B01-T1b OBS "sau khi cap, token cu chua thay gia von"; fi
NF2=$(relogin stfnf)
tv2=$(printf '%s' "$NF2" | cut -d. -f2 | base64 -d 2>/dev/null | grep -o '"tv":[0-9]*')
req GET /products/$PB/stock-movements "$NF2"; chk B01-T2 200 "" "STAFF da cap co, token moi: so kho 200 ($tv2)"
req GET /products/$PB/batches "$NF2"; chk B01-T2b 200 "" "STAFF da cap co: lo 200"
req GET /products/$PB "$NF2"; if has '"average_cost"' && has '"purchase_price"'; then rec B01-T2c PASS "STAFF da cap co thay gia nhap, gia von"; else rec B01-T2c FAIL "STAFF da cap co khong thay gia"; fi
req PATCH /users/$NF_ID "$A" '{"permissions":{"grant":[],"revoke":[]}}'; chk B01-REVOKE 200 "" "ADMIN thu co (grant rong)"
req GET /products/$PB/stock-movements "$NF2"; if [ "$CODE" = 401 ]; then rec B01-T3 PASS "thu co: token cu bi 401 (tokenVersion tang)"; else rec B01-T3 FAIL "thu co: token cu van dung duoc HTTP $CODE"; fi
NF3=$(relogin stfnf)
tv3=$(printf '%s' "$NF3" | cut -d. -f2 | base64 -d 2>/dev/null | grep -o '"tv":[0-9]*')
req GET /products/$PB/stock-movements "$NF3"; chk B01-T4 403 PERMISSION_DENIED "dang nhap lai sau thu co: so kho 403 ($tv3)"
req GET /products/$PB "$NF3"; if has '"average_cost"\|"purchase_price"'; then rec B01-T4b FAIL "sau thu co van thay gia"; else rec B01-T4b PASS "sau thu co khong thay gia nhap, gia von"; fi
echo "$NF3" > "$S/rr_stfnf.tok"; ST=$NF3
# thu co ro rang khi STAFF-UQ
req PATCH /users/$UQ_ID "$A" '{"permissions":{"grant":[],"revoke":["product.write"]}}'; echo "revoke on stfuq HTTP=$CODE"
UQ2=$(relogin stfuq)
req GET /products/$PB/stock-movements "$UQ2"; chk B01-UQ-revoke 403 PERMISSION_DENIED "STAFF-UQ bi thu co: so kho 403"
req GET /products/$PB "$UQ2"; if has '"average_cost"'; then rec B01-UQ-revoke-b FAIL "STAFF-UQ bi thu co van thay gia von"; else rec B01-UQ-revoke-b PASS "STAFF-UQ bi thu co khong thay gia von"; fi
req PATCH /users/$UQ_ID "$A" '{"permissions":{"grant":["product.write"],"revoke":[]}}'
U=$(relogin stfuq); echo "$U" > "$S/rr_stfuq.tok"

# ============ B-02: SKU/barcode khong phan biet hoa thuong
echo "== B-02 =="
mk "$A" "{\"name\":\"Ma goc $TS\",\"sku\":\"AbC-$TS\",\"barcode\":\"BcX-$TS\",\"selling_price\":1000}"; PS=$P; chk B02-00 201 "" "tao SKU AbC-$TS, barcode BcX-$TS"
req GET /products/$PS "$A"; if [ "$(jf sku)" = "AbC-$TS" ] && [ "$(jf barcode)" = "BcX-$TS" ]; then rec B02-01 PASS "gia tri luu giu nguyen cach nhap (AbC-/BcX-)"; else rec B02-01 FAIL "gia tri luu bi doi: $(jf sku) $(jf barcode)"; fi
for v in "abc-$TS" "ABC-$TS" "aBc-$TS" "  abc-$TS  " " ABC-$TS"; do
  req POST /products "$A" "{\"name\":\"trung sku\",\"sku\":\"$v\",\"selling_price\":1000}"; chk "B02-SKU[$v]" 409 SKU_ALREADY_USED "tao SKU '$v' khac hoa thuong/khoang trang"
done
for v in "bcx-$TS" "BCX-$TS" "  bcx-$TS "; do
  req POST /products "$A" "{\"name\":\"trung bc\",\"sku\":\"RR$TS-BX$RANDOM\",\"barcode\":\"$v\",\"selling_price\":1000}"; chk "B02-BC[$v]" 409 BARCODE_ALREADY_USED "tao barcode '$v'"
done
n=0; for v in "AbC_$TS" "AbC.$TS" "AbC $TS" "AbC-$TS-" "AbC/$TS" "AbC+$TS"; do n=$((n+1))
  req POST /products "$A" "{\"name\":\"khac dac biet $n\",\"sku\":\"$v\",\"barcode\":\"BcX$n-$TS\",\"selling_price\":1000}"; chk "B02-SPECIAL[$v]" 201 "" "SKU '$v' chi khac ky tu dac biet: duoc tao"
done
mk "$A" "{\"name\":\"Viet $TS\",\"sku\":\"\u0110\u01af\u1edcNG-$TS\",\"barcode\":\"\u0102N-$TS\",\"selling_price\":1000}"; PV=$P; chk B02-VN0 201 "" "tao SKU ĐƯỜNG-/barcode ĂN-"
req POST /products "$A" "{\"name\":\"viet thuong\",\"sku\":\"\u0111\u01b0\u1eddng-$TS\",\"selling_price\":1000}"; chk B02-VN1 409 SKU_ALREADY_USED "SKU tieng Viet khac hoa thuong"
req POST /products "$A" "{\"name\":\"viet bc\",\"sku\":\"RR$TS-VB\",\"barcode\":\"\u0103n-$TS\",\"selling_price\":1000}"; chk B02-VN2 409 BARCODE_ALREADY_USED "barcode tieng Viet khac hoa thuong"
req POST /products "$A" "{\"name\":\"viet khong dau\",\"sku\":\"DUONG-$TS\",\"barcode\":\"AN-$TS\",\"selling_price\":1000}"; chk B02-VN3 201 "" "khong dau (DUONG/AN) la ma khac"
req GET "/products/by-barcode/%C4%83n-$TS" "$A"; if [ "$CODE" = 200 ] && [ "$(jf id)" = "$PV" ]; then rec B02-VN4 PASS "by-barcode tieng Viet chu thuong tim ra"; else rec B02-VN4 FAIL "by-barcode ăn-: HTTP $CODE"; fi
for v in "bcx-$TS" "BCX-$TS" "bCx-$TS" "BcX-$TS" "%20bcx-$TS%20"; do
  req GET "/products/by-barcode/$v" "$ST"; if [ "$CODE" = 200 ] && [ "$(jf id)" = "$PS" ] && [ "$(jf barcode)" = "BcX-$TS" ]; then rec "B02-BYBC[$v]" PASS "by-barcode '$v' tra dung san pham, barcode luu 'BcX-$TS'"; else rec "B02-BYBC[$v]" FAIL "by-barcode '$v' HTTP $CODE"; fi
done
req GET "/products/barcode/bcx-$TS" "$ST"; chk B02-BYBC-legacy 200 "" "duong cu /barcode/ cung khong phan biet hoa thuong"
req GET "/products/by-barcode/BcX_$TS" "$ST"; chk B02-BYBC-special 404 NOT_FOUND "by-barcode khac ky tu dac biet: 404"
req GET "/products?q=abc-$TS" "$A"; if has "AbC-$TS"; then rec B02-LST PASS "tim q theo SKU khong phan biet hoa thuong"; else rec B02-LST FAIL "q=abc- khong thay"; fi
mk "$A" "{\"name\":\"Sua $TS\",\"sku\":\"SUA-$TS\",\"barcode\":\"SUAB-$TS\",\"selling_price\":1000}"; PU=$P
req PATCH /products/$PU "$A" "{\"sku\":\"abc-$TS\"}"; chk B02-UPD1 409 SKU_ALREADY_USED "PATCH SKU trung khac hoa thuong"
req PATCH /products/$PU "$A" "{\"barcode\":\"BCX-$TS\"}"; chk B02-UPD2 409 BARCODE_ALREADY_USED "PATCH barcode trung khac hoa thuong"
req PATCH /products/$PU "$A" "{\"sku\":\"sua-$TS\",\"barcode\":\"suab-$TS\"}"; if [ "$CODE" = 200 ] && [ "$(jf sku)" = "sua-$TS" ] && [ "$(jf barcode)" = "suab-$TS" ]; then rec B02-UPD3 PASS "doi SKU/barcode chi khac hoa thuong cua chinh no: 200, luu nhu nhap"; else rec B02-UPD3 FAIL "PATCH doi hoa thuong chinh no: HTTP $CODE $(ec)"; fi
req PATCH /products/$PU "$A" "{\"sku\":\"  SUA-$TS  \"}"; if [ "$CODE" = 200 ] && [ "$(jf sku)" = "SUA-$TS" ]; then rec B02-UPD4 PASS "PATCH SKU co khoang trang: trim, luu SUA-"; else rec B02-UPD4 FAIL "PATCH SKU trim: HTTP $CODE $(jf sku)"; fi
req DELETE /products/$PU "$A"; chk B02-DEL 204 "" "xoa mem san pham SUA-"
mk "$A" "{\"name\":\"Dung lai ma $TS\",\"sku\":\"sua-$TS\",\"barcode\":\"SUAB-$TS\",\"selling_price\":1000}"; PR=$P; chk B02-REUSE 201 "" "tao lai SKU/barcode cua san pham da xoa (khac hoa thuong): duoc phep"
req POST /products/$PU/restore "$A"; chk B02-RESTORE 409 "" "khoi phuc khi ma da bi dung (khac hoa thuong): chan"; echo "   restore code=$(ec)"
req DELETE /products/$PR "$A"; req POST /products/$PU/restore "$A"; chk B02-RESTORE2 200 "" "khoi phuc khi ma da ranh"
req POST /products "$CT" "{\"name\":\"C cung ma\",\"sku\":\"abc-$TS\",\"barcode\":\"BCX-$TS\",\"selling_price\":1000}"; chk B02-ISO 201 "" "cua hang C dung cung SKU/barcode khac hoa thuong"
req GET "/products/by-barcode/bcx-$TS" "$CT"; if has "C cung ma"; then rec B02-ISO2 PASS "by-barcode o C chi tra san pham cua C"; else rec B02-ISO2 FAIL "by-barcode C: $BODY"; fi
RID=$(uuid7)
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"sku\":\"ReP-$TS\",\"barcode\":\"RePB-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; C1=$CODE; I1=$(jf id)
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"sku\":\"ReP-$TS\",\"barcode\":\"RePB-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; C2=$CODE; I2=$(jf id)
if [ "$C1" = 201 ] && [ "$C2" = 200 ] && [ "$I1" = "$I2" ]; then rec B02-REPLAY PASS "gui lai cung id, cung noi dung: 201 roi 200 cung san pham, khong bao trung"; else rec B02-REPLAY FAIL "replay $C1/$C2 ($(ec))"; fi
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"sku\":\"  ReP-$TS \",\"barcode\":\" RePB-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; chk B02-REPLAY-TRIM 200 "" "replay cung id, SKU/barcode co khoang trang dau cuoi: van 200"
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"sku\":\"rep-$TS\",\"barcode\":\"RePB-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; rec B02-REPLAY-CASE OBS "replay cung id nhung SKU doi hoa thuong: HTTP $CODE $(ec)"
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 khac $TS\",\"sku\":\"ReP-$TS\",\"barcode\":\"RePB-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; chk B02-REPLAY-DIFF 409 DUPLICATE_REQUEST "replay cung id, khac ten: 409 DUPLICATE_REQUEST"
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"selling_price\":2000,\"purchase_price\":1000}"; chk B02-REPLAY-NOSKU 200 "" "replay khong gui SKU/barcode: 200 san pham cu"
req POST /products "$CT" "{\"id\":\"$RID\",\"name\":\"Replay B02 $TS\",\"sku\":\"ReP-$TS\",\"selling_price\":2000,\"purchase_price\":1000}"; chk B02-REPLAY-ISO 409 DUPLICATE_REQUEST "replay cung id tu cua hang khac: 409"
rb1="Race-$TS"; rb2="rACE-$TS"
( req POST /products "$A" "{\"name\":\"RC1\",\"sku\":\"$rb1\",\"selling_price\":1000}"; echo "$CODE" > "$S/rr_race_1.code" ) & ( req POST /products "$A" "{\"name\":\"RC2\",\"sku\":\"$rb2\",\"selling_price\":1000}"; echo "$CODE" > "$S/rr_race_2.code" ) & wait
r1=$(cat "$S/rr_race_1.code"); r2=$(cat "$S/rr_race_2.code"); echo "  race khac hoa thuong: $r1 / $r2"
if { [ "$r1" = 201 ] && [ "$r2" = 409 ]; } || { [ "$r1" = 409 ] && [ "$r2" = 201 ]; }; then rec B02-RACE PASS "tao song song SKU khac hoa thuong: $r1/$r2 (dung 1 thanh cong)"; else rec B02-RACE FAIL "tao song song SKU khac hoa thuong: $r1/$r2"; fi

# ============ O-04
echo "== O-04 =="
mk "$A" "{\"name\":\"Ngung ban $TS\",\"sku\":\"NB-$TS\",\"barcode\":\"NBB-$TS\",\"selling_price\":5000}"; PN=$P
req GET "/products/by-barcode/NBB-$TS" "$ST"; if [ "$CODE" = 200 ] && has '"business_status": *"ON_SALE"'; then rec O04-01 PASS "by-barcode ON_SALE: 200, business_status=ON_SALE"; else rec O04-01 FAIL "O04-01 HTTP $CODE"; fi
req PATCH /products/$PN "$A" '{"business_status":"STOP_SELLING"}'; chk O04-02pre 200 "" "chuyen STOP_SELLING"
for tk in A:ADMIN M:MANAGER ST:STAFF-khong-co U:STAFF-co-co; do v=${tk%%:*}; n=${tk##*:}; tok=${!v}
  req GET "/products/by-barcode/nbb-$TS" "$tok"; if [ "$CODE" = 200 ] && [ "$(jf id)" = "$PN" ] && has '"business_status": *"STOP_SELLING"'; then rec "O04-02-$v" PASS "$n: by-barcode STOP_SELLING tra 200 + business_status (tra chu thuong)"; else rec "O04-02-$v" FAIL "$n: HTTP $CODE"; fi
done
req GET "/products/barcode/NBB-$TS" "$ST"; if [ "$CODE" = 200 ] && has STOP_SELLING; then rec O04-03 PASS "duong cu /barcode/ cung tra STOP_SELLING"; else rec O04-03 FAIL "legacy HTTP $CODE"; fi
req DELETE /products/$PN "$A"; chk O04-04pre 204 "" "xoa mem san pham ngung ban (ton 0)"
req GET "/products/by-barcode/NBB-$TS" "$ST"; chk O04-04 404 NOT_FOUND "by-barcode san pham da xoa mem: 404"
req GET "/products/by-barcode/nbb-$TS" "$A"; chk O04-04b 404 NOT_FOUND "by-barcode (thuong) san pham da xoa mem, ADMIN: 404"
req POST /products/$PN/restore "$A"; chk O04-05pre 200 "" "khoi phuc"
req GET "/products/by-barcode/NBB-$TS" "$ST"; if [ "$CODE" = 200 ] && has STOP_SELLING; then rec O04-05 PASS "sau khoi phuc: van STOP_SELLING va tra cuu duoc"; else rec O04-05 FAIL "restore HTTP $CODE"; fi
req PATCH /products/$PN "$A" '{"business_status":"ON_SALE"}'
req GET "/products/by-barcode/NBB-$TS" "$ST"; if has '"business_status": *"ON_SALE"'; then rec O04-06 PASS "mo ban lai: ON_SALE"; else rec O04-06 FAIL "ON_SALE lai"; fi
req GET "/products/by-barcode/NBB-$TS" "$CT"; chk O04-07 404 NOT_FOUND "store C tra ma store A: 404"
anon GET "/products/by-barcode/NBB-$TS"; chk O04-08 401 "" "khong token: 401"
req PATCH /products/$PN "$A" '{"business_status":"STOP_SELLING"}'
{ echo "TS=$TS"; echo "SUP=$SUP"; echo "PB=$PB"; echo "PCB=$PCB"; echo "PS=$PS"; echo "PV=$PV"; echo "PU=$PU"; echo "PR=$PR"; echo "PN=$PN"; echo "RID=$RID"; } > "$IDS"
echo "DONE $IDS"
