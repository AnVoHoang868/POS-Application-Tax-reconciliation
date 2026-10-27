#!/usr/bin/env bash
# QA M2 black-box API checks against http://localhost:8002/api/v1
# Ghi kết quả vào RES; mỗi dòng: ID|PASS/FAIL/OBS|HTTP|mô tả|trích body
S=/c/Users/KETOAN-PC/AppData/Local/Temp/claude/C--Users-KETOAN-PC-AndroidStudioProjects-POS-Application-Tax-reconciliation/1d62fb15-ded5-4729-9cb3-50dca0e74ebb/scratchpad
RES="$S/m2_rerun_results.txt"
: > "$RES"
B=http://localhost:8002/api/v1
TS=$(date +%s)
A=$(cat "$S/rr_admin.tok"); M=$(cat "$S/rr_mgr.tok"); ST=$(cat "$S/rr_stfnf.tok"); U=$(cat "$S/rr_stfuq.tok")
IDS="$S/m2_ids_$TS.env"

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
# Cửa hàng C (cách ly)
req POST /auth/register-store "" "{\"store_name\":\"QA M2 Cua hang C $TS\",\"admin_name\":\"QA M2 Admin C\",\"email\":\"qa-m2-storec-$TS@example.com\",\"password\":\"QaCheckC2026\"}"
CT=$(printf '%s' "$BODY" | grep -o '"access_token": *"[^"]*"' | head -1 | sed -E 's/.*"([^"]+)"$/\1/')
CSTORE_ID=$(printf '%s' "$BODY" | grep -o '"store": *{[^}]*"id": *"[^"]*"' | grep -o '"id": *"[^"]*"' | tail -1 | sed -E 's/.*"([^"]+)"$/\1/')
echo "store C register HTTP=$CODE token=${#CT}"
echo "CT_ID=$CT" > /dev/null

# Danh mục + nhà cung cấp
req POST /categories "$A" "{\"name\":\"QA M2 Do uong $TS\",\"description\":\"danh mục kiểm thử\"}"; CAT1=$(jf id); echo "CAT1=$CAT1 HTTP=$CODE"
req POST /categories "$A" "{\"name\":\"QA M2 Rong $TS\"}"; CAT_E=$(jf id)
req POST /suppliers "$A" "{\"name\":\"QA M2 NCC $TS\"}"; SUP=$(jf id); echo "SUP=$SUP HTTP=$CODE"

# Helper tạo sản phẩm
mk(){ # token json -> sets P
  req POST /products "$1" "$2"; P=$(jf id); PC=$CODE
}

mk "$A" "{\"name\":\"Ca phe QA $TS\",\"sku\":\"QA$TS-G1\",\"barcode\":\"QA${TS}BC1\",\"product_type\":\"GOODS\",\"selling_price\":150000,\"purchase_price\":100000,\"category_id\":\"$CAT1\",\"min_stock_alert\":0}"; PA=$P; echo "PA=$PA HTTP=$PC"
mk "$A" "{\"name\":\"Chuot QA $TS\",\"sku\":\"QA$TS-MOUSE\",\"barcode\":\"QA${TS}MOU\",\"selling_price\":200000,\"purchase_price\":120000}"; PMOUSE=$P
mk "$A" "{\"name\":\"Ban phim QA $TS\",\"sku\":\"QA$TS-KEY\",\"barcode\":\"QA${TS}KEY\",\"selling_price\":300000,\"purchase_price\":80000}"; PKEY=$P
mk "$A" "{\"name\":\"Hang sap het QA $TS\",\"sku\":\"QA$TS-LOW\",\"barcode\":\"QA${TS}LOW\",\"selling_price\":50000,\"purchase_price\":30000,\"min_stock_alert\":5}"; PLOW=$P
mk "$A" "{\"name\":\"Han dung QA $TS\",\"sku\":\"QA$TS-EXP\",\"barcode\":\"QA${TS}EXP\",\"selling_price\":70000,\"purchase_price\":40000,\"track_expiry\":true}"; PEXP=$P
mk "$A" "{\"name\":\"Hang het han QA $TS\",\"sku\":\"QA$TS-NEXP\",\"barcode\":\"QA${TS}NX\",\"selling_price\":70000,\"purchase_price\":40000}"; PNEXP=$P
mk "$A" "{\"name\":\"Dich vu QA $TS\",\"sku\":\"QA$TS-SRV\",\"product_type\":\"SERVICE\",\"selling_price\":100000}"; PSRV=$P
mk "$A" "{\"name\":\"Linh kien combo QA $TS\",\"sku\":\"QA$TS-CMP\",\"barcode\":\"QA${TS}CMP\",\"selling_price\":10000,\"purchase_price\":5000}"; PCMP=$P
mk "$A" "{\"name\":\"Hang loai doi QA $TS\",\"sku\":\"QA$TS-TYPE\",\"barcode\":\"QA${TS}TYP\",\"selling_price\":20000,\"purchase_price\":10000}"; PTYPE=$P
mk "$A" "{\"name\":\"Hang xoa QA $TS\",\"sku\":\"QA$TS-DEL\",\"barcode\":\"QA${TS}DEL\",\"selling_price\":20000,\"purchase_price\":10000}"; PDEL=$P
mk "$A" "{\"name\":\"Hang xoa tu do QA $TS\",\"sku\":\"QA$TS-DEL0\",\"barcode\":\"QA${TS}DL0\",\"selling_price\":20000,\"purchase_price\":10000}"; PDEL0=$P
mk "$A" "{\"name\":\"Combo QA $TS\",\"sku\":\"QA$TS-CB1\",\"product_type\":\"COMBO\",\"selling_price\":450000}"; PC1=$P
mk "$A" "{\"name\":\"Combo dich vu QA $TS\",\"sku\":\"QA$TS-CB2\",\"product_type\":\"COMBO\",\"selling_price\":100000}"; PC2=$P
mk "$A" "{\"name\":\"Combo ti le QA $TS\",\"sku\":\"QA$TS-CB3\",\"product_type\":\"COMBO\",\"selling_price\":200000}"; PC3=$P
mk "$A" "{\"name\":\"Combo tro QA $TS\",\"sku\":\"QA$TS-CB4\",\"product_type\":\"COMBO\",\"selling_price\":5}"; PC4=$P
echo "PMOUSE=$PMOUSE PKEY=$PKEY PEXP=$PEXP PSRV=$PSRV PC1=$PC1 PC2=$PC2 PC3=$PC3"

# Nhập kho (M3) để có tồn và sổ kho
rcpt(){ # json lines
  local rid; rid=$(uuid7)
  req POST /import-receipts "$A" "{\"id\":\"$rid\",\"supplier_id\":\"$SUP\",\"lines\":[$1],\"paid_amount\":0}"
  RCODE=$CODE; RBODY=$BODY
}
rcpt "{\"product_id\":\"$PMOUSE\",\"quantity\":3,\"unit_price\":120000},{\"product_id\":\"$PKEY\",\"quantity\":5,\"unit_price\":80000},{\"product_id\":\"$PLOW\",\"quantity\":3,\"unit_price\":30000}"; echo "receipt1 HTTP=$RCODE"
rcpt "{\"product_id\":\"$PEXP\",\"quantity\":4,\"unit_price\":40000,\"batch_code\":\"LOT2\",\"expiry_date\":\"2027-06-01\"},{\"product_id\":\"$PEXP\",\"quantity\":2,\"unit_price\":40000,\"batch_code\":\"LOT1\",\"expiry_date\":\"2026-11-10\"}"; echo "receipt2 HTTP=$RCODE"
rcpt "{\"product_id\":\"$PTYPE\",\"quantity\":1,\"unit_price\":10000}"; echo "receipt3(type) HTTP=$RCODE"
rcpt "{\"product_id\":\"$PDEL\",\"quantity\":2,\"unit_price\":10000}"; echo "receipt4(del) HTTP=$RCODE"
rcpt "{\"product_id\":\"$PSRV\",\"quantity\":1,\"unit_price\":10000}"; RSRV_CODE=$RCODE; RSRV_BODY=$RBODY; echo "receipt-SERVICE HTTP=$RCODE"
rcpt "{\"product_id\":\"$PA\",\"quantity\":1,\"unit_price\":100000}"; echo "receipt5(PA) HTTP=$RCODE"

echo "== TC CHECKS =="
# ---------------- CAT
req POST /categories "$A" "{\"name\":\"QA M2 Cat moi $TS\"}"; chk CAT-01 201 "" "ADMIN tạo danh mục hợp lệ"
req POST /categories "$A" "{\"name\":\"qa m2 do uong $TS\"}"; chk CAT-02 409 CATEGORY_NAME_ALREADY_USED "trùng tên khác hoa thường"
req POST /categories "$A" "{\"name\":\"   \"}"; chk CAT-03 400 VALIDATION_FAILED "tên toàn khoảng trắng"
req POST /categories "$A" "{\"name\":\"$(printf 'a%.0s' {1..256})\"}"; chk CAT-04 400 VALIDATION_FAILED "tên 256 ký tự"
req DELETE /categories/$CAT1 "$A"; chk CAT-05 422 CATEGORY_NOT_EMPTY "xóa danh mục còn sản phẩm"
req DELETE /categories/$CAT_E "$A"; chk CAT-06 204 "" "xóa danh mục rỗng"
req GET /categories "$A"; has "QA M2 Rong $TS" && rec CAT-06b FAIL "danh mục đã xóa còn trong danh sách" || rec CAT-06b PASS "danh mục đã xóa không còn trong danh sách"
req POST /categories "$ST" "{\"name\":\"QA M2 STF $TS\"}"; chk CAT-07 403 PERMISSION_DENIED "STAFF tạo danh mục"
req PATCH /categories/$CAT1 "$A" "{\"status\":\"INACTIVE\"}"; chk CAT-08 200 "" "ADMIN đổi trạng thái danh mục"
req PATCH /categories/$CAT1 "$A" "{\"status\":\"ACTIVE\"}"
req GET /categories "$ST"; chk CAT-10 200 "" "STAFF xem danh mục"
req DELETE /categories/$CAT1 "$CT"; chk CAT-09 404 NOT_FOUND "store C xóa danh mục store A"
req PATCH /categories/$CAT1 "$CT" "{\"name\":\"hack\"}"; chk CAT-09b 404 NOT_FOUND "store C sửa danh mục store A"

# ---------------- PRD create
req POST /products "$A" "{\"name\":\"$(printf 'b%.0s' {1..256})\",\"selling_price\":1000}"; chk PRD-01a 400 VALIDATION_FAILED "tên 256 ký tự"
req POST /products "$A" "{\"name\":\"$(printf 'b%.0s' {1..255})\",\"sku\":\"QA$TS-L255\",\"selling_price\":1000}"; chk PRD-01b 201 "" "tên 255 ký tự hợp lệ"
req POST /products "$A" "{\"name\":\"Gia 0 $TS\",\"selling_price\":0}"; chk PRD-02a 400 VALIDATION_FAILED "giá bán 0"
req POST /products "$A" "{\"name\":\"Gia 1 $TS\",\"selling_price\":1,\"sku\":\"QA$TS-P1\"}"; chk PRD-02b 201 "" "giá bán 1 (biên dưới)"
req POST /products "$A" "{\"name\":\"Gia max $TS\",\"selling_price\":1000000000000}"; chk PRD-02c 400 VALIDATION_FAILED "giá bán 1.000.000.000.000"
req POST /products "$A" "{\"name\":\"Ton truc tiep $TS\",\"selling_price\":1000,\"stock_quantity\":5}"; chk PRD-03 400 VALIDATION_FAILED "gửi stock_quantity khi tạo"
req POST /products "$A" "{\"name\":\"Ma tu sinh $TS\",\"selling_price\":1000}"; SK=$(jf sku); printf '%s' "$SK" | grep -Eq '^SP[0-9]{6}$' && chkx PRD-04 "sku tự sinh đúng định dạng: $SK" 0 || chkx PRD-04 "sku tự sinh sai: $SK" 1
req POST /products "$A" "{\"name\":\"Trung sku $TS\",\"sku\":\"QA$TS-G1\",\"selling_price\":1000}"; chk PRD-05 409 SKU_ALREADY_USED "trùng SKU"
req POST /products "$A" "{\"name\":\"Trung barcode $TS\",\"sku\":\"QA$TS-X1\",\"barcode\":\"QA${TS}BC1\",\"selling_price\":1000}"; chk PRD-06 409 BARCODE_ALREADY_USED "trùng barcode"
req POST /products "$A" "{\"name\":\"Trung barcode trim $TS\",\"sku\":\"QA$TS-X2\",\"barcode\":\"  QA${TS}BC1  \",\"selling_price\":1000}"; chk PRD-07 409 BARCODE_ALREADY_USED "barcode có khoảng trắng vẫn trùng"
req POST /products "$A" "{\"name\":\"Trung sku hoa $TS\",\"sku\":\"qa$TS-g1\",\"selling_price\":1000}"; chk EG-03a 409 SKU_ALREADY_USED "B-02 SKU khac hoa thuong bi coi la trung"
req POST /products "$A" "{\"name\":\"Trung barcode hoa $TS\",\"sku\":\"QA$TS-X3\",\"barcode\":\"qa${TS}bc1\",\"selling_price\":1000}"; chk EG-03b 409 BARCODE_ALREADY_USED "B-02 barcode khac hoa thuong bi coi la trung"
req POST /products "$A" "{\"name\":\"SERVICE co bao hanh $TS\",\"product_type\":\"SERVICE\",\"track_warranty\":true,\"warranty_days\":30,\"selling_price\":1000}"; chk PRD-10 400 VALIDATION_FAILED "SERVICE bật bảo hành"
req POST /products "$A" "{\"name\":\"SERVICE co han $TS\",\"product_type\":\"SERVICE\",\"track_expiry\":true,\"selling_price\":1000}"; chk PRD-11 400 VALIDATION_FAILED "SERVICE bật hạn dùng"
req POST /products "$A" "{\"name\":\"Bao hanh 36501 $TS\",\"selling_price\":1000,\"track_warranty\":true,\"warranty_days\":36501}"; chk PRD-12a 400 VALIDATION_FAILED "bảo hành 36501 ngày"
req POST /products "$A" "{\"name\":\"Bao hanh 36500 $TS\",\"sku\":\"QA$TS-W1\",\"selling_price\":1000,\"track_warranty\":true,\"warranty_days\":36500}"; chk PRD-12b 201 "" "bảo hành 36500 ngày (biên)"
req POST /products "$A" "{\"name\":\"Thue la $TS\",\"selling_price\":1000,\"tax_category_code\":\"KHONG_TON_TAI\"}"; chk PRD-13 422 TAX_CATEGORY_UNKNOWN "nhóm thuế không tồn tại"
req POST /products "$A" "{\"name\":\"Han dung moi $TS\",\"sku\":\"QA$TS-E2\",\"selling_price\":1000,\"track_expiry\":true}"; chk PRD-14 201 "" "GOODS bật hạn dùng, tồn 0"
req POST /products "$A" "{\"name\":\"Thue mac dinh $TS\",\"sku\":\"QA$TS-TX\",\"selling_price\":1000}"; TXC=$(jf tax_category_code); [ -n "$TXC" ] && rec PRD-17 PASS "tax mặc định của cửa hàng: $TXC" || rec PRD-17 FAIL "không có tax_category_code"
req POST /products "$A" "{\"name\":\"Dich vu tach $TS\",\"sku\":\"QA$TS-SV2\",\"product_type\":\"SERVICE\",\"selling_price\":1000}"; has '"is_inventory_tracked": *false' && rec PRD-20 PASS "SERVICE: is_inventory_tracked=false" || rec PRD-20 FAIL "SERVICE không ghi is_inventory_tracked=false"
req POST /products "$A" "{\"name\":\"Combo tro $TS\",\"sku\":\"QA$TS-CB9\",\"product_type\":\"COMBO\",\"track_expiry\":true,\"selling_price\":1000}"; chk PRD-21 400 VALIDATION_FAILED "COMBO bật hạn dùng"
req POST /products "$A" "{\"name\":\"Ma tu sinh 2 $TS\",\"selling_price\":1000,\"barcode\":\"\"}"; chk PRD-26a 201 "" "barcode rỗng được phép"
req POST /products "$A" "{\"name\":\"Ma tu sinh 3 $TS\",\"selling_price\":1000,\"barcode\":\"\"}"; chk PRD-26b 201 "" "barcode rỗng trùng lặp không bị chặn"
req POST /products "$A" "{\"name\":\"UUID4 $TS\",\"id\":\"b5f0a3d2-6c1e-4a8b-9f10-1234567890ab\",\"selling_price\":1000}"; chk PRD-23 400 VALIDATION_FAILED "id không phải UUIDv7"
req POST /products "$A" "{\"name\":\"Gia von $TS\",\"sku\":\"QA$TS-PP\",\"selling_price\":1000,\"purchase_price\":700}"; has '"purchase_price": *700' && rec PRD-24 PASS "ADMIN thấy purchase_price khi tạo" || rec PRD-24 FAIL "ADMIN không thấy purchase_price"
req POST /products "" "{\"name\":\"Anon\",\"selling_price\":1000}"; anon POST /products; chk PRD-25 401 "" "không token tạo sản phẩm"

# Replay idempotent
RID=$(uuid7)
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay $TS\",\"sku\":\"QA$TS-RP\",\"selling_price\":20000,\"purchase_price\":10000}"; C1=$CODE; RP1=$(jf id)
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay $TS\",\"sku\":\"QA$TS-RP\",\"selling_price\":20000,\"purchase_price\":10000}"; C2=$CODE; RP2=$(jf id)
[ "$C1" = "201" ] && [ "$C2" = "200" ] && [ "$RP1" = "$RP2" ] && rec PRD-15 PASS "replay cùng id trả 200 và cùng sản phẩm" || rec PRD-15 FAIL "replay: $C1/$C2 $RP1 $RP2"
req POST /products "$A" "{\"id\":\"$RID\",\"name\":\"Replay khac $TS\",\"sku\":\"QA$TS-RP\",\"selling_price\":20000,\"purchase_price\":10000}"; chk PRD-16 409 DUPLICATE_REQUEST "cùng id khác nội dung"
req POST /products "$ST" "{\"name\":\"STAFF tao $TS\",\"selling_price\":1000}"; chk PRD-18 403 PERMISSION_DENIED "STAFF tạo sản phẩm"
req POST /products "$U" "{\"name\":\"UQ tao $TS\",\"sku\":\"QA$TS-UQ\",\"selling_price\":1000}"; chk PRD-18b 201 "" "STAFF được ủy quyền product.write tạo sản phẩm"
req POST /products "$M" "{\"name\":\"MGR tao $TS\",\"sku\":\"QA$TS-MG\",\"selling_price\":1000}"; chk PRD-18c 201 "" "MANAGER tạo sản phẩm"
req POST /products "$A" "{\"name\":\"Ton 0 $TS\",\"sku\":\"QA$TS-Z0\",\"selling_price\":1000}"; has '"stock_quantity": *"0' && rec PRD-19 PASS "tồn khởi tạo 0" || rec PRD-19 FAIL "tồn khởi tạo không phải 0"

# ---------------- PRD update / ACL
req PATCH /products/$PA "$A" "{\"stock_quantity\":\"99\"}"; chk UPD-01 400 VALIDATION_FAILED "PATCH stock_quantity"
req PATCH /products/$PA "$A" "{\"selling_price\":0}"; chk UPD-12 400 VALIDATION_FAILED "PATCH giá bán 0"
req PATCH /products/$PA "$A" "{\"ten_khong_ton_tai\":\"x\"}"; chk UPD-10 400 VALIDATION_FAILED "PATCH trường lạ"
req PATCH /products/00000000-0000-7000-8000-000000000000 "$A" "{\"name\":\"x\"}"; chk UPD-11 404 NOT_FOUND "PATCH sản phẩm không tồn tại"
req PATCH /products/$PMOUSE "$A" "{\"barcode\":\"QA${TS}BC1\"}"; chk UPD-08 409 BARCODE_ALREADY_USED "PATCH barcode trùng"
req PATCH /products/$PA "$A" "{\"category_id\":\"$CSTORE_ID\"}"; chk UPD-09 400 VALIDATION_FAILED "PATCH category_id không thuộc cửa hàng"
req PATCH /products/$PTYPE "$A" "{\"product_type\":\"SERVICE\"}"; chk UPD-04 409 PRODUCT_TYPE_LOCKED "đổi loại khi đã có sổ kho"
req PATCH /products/$PTYPE "$A" "{\"product_type\":\"COMBO\"}"; chk UPD-04b 409 PRODUCT_TYPE_LOCKED "đổi loại sang COMBO khi đã có sổ kho"
req PATCH /products/$PNEXP "$A" "{\"product_type\":\"SERVICE\"}"; chk UPD-03 200 "" "đổi loại GOODS→SERVICE khi chưa có sổ kho"
req PATCH /products/$PNEXP "$A" "{\"product_type\":\"GOODS\"}"; chk UPD-03b 200 "" "đổi SERVICE→GOODS khi chưa có sổ kho"
req PATCH /products/$PMOUSE "$A" "{\"track_expiry\":true}"; chk UPD-05a 409 STATE_CONFLICT "bật hạn dùng khi còn tồn"
req PATCH /products/$PNEXP "$A" "{\"track_expiry\":true}"; chk UPD-05b 200 "" "bật hạn dùng khi tồn 0"
req PATCH /products/$PA "$M" "{\"name\":\"Ca phe QA sua $TS\"}"; chk ACL-14 200 "" "MANAGER sửa sản phẩm"
req PATCH /products/$PA "$ST" "{\"name\":\"STAFF sua\"}"; chk ACL-03 403 PERMISSION_DENIED "STAFF sửa sản phẩm"
req PATCH /products/$PA "$U" "{\"name\":\"Ca phe QA sua $TS\"}"; chk ACL-03b 200 "" "STAFF ủy quyền sửa sản phẩm"
req PATCH /products/$PA "$A" "{\"selling_price\":160000}"; chk PRC-01a 200 "" "ADMIN sửa giá bán 150.000→160.000"
req PATCH /products/$PA "$A" "{\"selling_price\":160000}"; chk PRC-03 200 "" "PATCH cùng giá (không đổi)"
req PATCH /products/$PA "$A" "{\"purchase_price\":110000}"; chk PRC-02a 200 "" "ADMIN sửa giá nhập"
req PATCH /products/$PA "$A" "{\"business_status\":\"STOP_SELLING\"}"; chk UPD-07 200 "" "ngừng kinh doanh"
req PATCH /products/$PA "$A" "{\"business_status\":\"ON_SALE\"}"; chk UPD-07b 200 "" "mở lại bán"

# ---------------- ACL reads
req GET /products/$PA "$A"; has '"purchase_price"' && rec ACL-01a PASS "ADMIN thấy purchase_price" || rec ACL-01a FAIL "ADMIN không thấy purchase_price"
req GET /products/$PA "$ST"; if has 'purchase_price\|average_cost' ; then rec ACL-09 FAIL "STAFF thấy giá nhập/giá vốn (chi tiết)"; else rec ACL-09 PASS "STAFF không thấy giá nhập/giá vốn (chi tiết)"; fi
req GET "/products?limit=200" "$ST"; if has 'purchase_price\|average_cost'; then rec ACL-01b FAIL "STAFF thấy giá nhập/giá vốn trong danh sách"; else rec ACL-01b PASS "STAFF danh sách không có giá nhập/giá vốn"; fi
req GET "/products/by-barcode/QA${TS}BC1" "$ST"; if has 'purchase_price\|average_cost'; then rec BC-01b FAIL "STAFF thấy giá trong by-barcode"; else rec BC-01b PASS "STAFF by-barcode không có giá nhập/giá vốn"; fi
req GET "/products/by-barcode/QA${TS}BC1" "$A"; chk BC-01 200 "" "by-barcode tìm thấy (ADMIN)"
req GET "/products/by-barcode/QA${TS}BC1" "$ST"; chk BC-01c 200 "" "by-barcode tìm thấy (STAFF)"
req GET "/products/by-barcode/%20QA${TS}BC1%20" "$ST"; chk BC-03 200 "" "by-barcode có khoảng trắng"
req GET "/products/by-barcode/QA${TS}NOPE" "$ST"; chk BC-02 404 NOT_FOUND "by-barcode không có"
req GET "/products/barcode/QA${TS}BC1" "$ST"; chk BC-05 200 "" "đường cũ /barcode/ vẫn hoạt động (đường ẩn)"
req GET "/products/by-barcode/QA${TS}DEL" "$ST"; obs BC-04-pre "trước xóa, tra cứu mã của PDEL (chỉ xem)"
req GET "/products/by-barcode/QA${TS}BC1" "$CT"; chk BC-07 404 NOT_FOUND "store C tra mã vạch store A"
req GET "/products/$PA" "$CT"; chk ISO-01 404 NOT_FOUND "store C xem sản phẩm store A"
req PATCH /products/$PA "$CT" "{\"name\":\"hack\"}"; chk ISO-02 404 NOT_FOUND "store C sửa sản phẩm store A"
out=$(curl -s -w '\n%{http_code}' -X POST "$B/products/$PA/images" -H "Authorization: Bearer $CT" -F "file=@C:/Users/KETOAN~1/AppData/Local/Temp/claude/C--Users-KETOAN-PC-AndroidStudioProjects-POS-Application-Tax-reconciliation/1d62fb15-ded5-4729-9cb3-50dca0e74ebb/scratchpad/img/small.jpg;type=image/jpeg"); CODE=$(printf '%s' "$out" | tail -n1); BODY=$(printf '%s' "$out" | sed '$d'); chk ISO-06 404 NOT_FOUND "store C tải ảnh store A"
req GET /products/$PA/stock-movements "$CT"; chk ISO-07 404 NOT_FOUND "store C xem sổ kho store A"
req GET /products/$PMOUSE/stock-movements "$ST"; chk ACL-08a 403 PERMISSION_DENIED "STAFF xem sổ kho"
req GET /products/$PMOUSE/stock-movements "$U"; chk ACL-08b 200 "" "B-01 STAFF co co product.write xem so kho"
req GET /products/$PMOUSE/stock-movements "$M"; chk ACL-08c 200 "" "MANAGER xem sổ kho"
req GET /products/$PMOUSE/stock-movements "$A"; chk ACL-08d 200 "" "ADMIN xem sổ kho"
req GET /products/$PMOUSE/batches "$ST"; chk ACL-10a 403 PERMISSION_DENIED "STAFF xem lô"
req GET /products/$PMOUSE/batches "$U"; if [ "$CODE" = "200" ]; then rec ACL-10b PASS "STAFF ủy quyền xem lô"; else rec ACL-10b FAIL "STAFF ủy quyền xem lô HTTP $CODE"; fi
out=$(curl -s -w '\n%{http_code}' -X POST "$B/products/$PA/images" -H "Authorization: Bearer $ST" -F "file=@C:/Users/KETOAN~1/AppData/Local/Temp/claude/C--Users-KETOAN-PC-AndroidStudioProjects-POS-Application-Tax-reconciliation/1d62fb15-ded5-4729-9cb3-50dca0e74ebb/scratchpad/img/small.jpg;type=image/jpeg"); CODE=$(printf '%s' "$out" | tail -n1); BODY=$(printf '%s' "$out" | sed '$d'); chk ACL-11 403 PERMISSION_DENIED "STAFF tải ảnh"
req PUT /products/$PC1/combo "$ST" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1}]}"; chk ACL-05 403 PERMISSION_DENIED "STAFF đặt combo"
req GET /products "" ; anon GET "/products"; chk ACL-13 401 "" "không token xem danh sách"
req GET /categories "$CT"; obs ISO-CAT "store C xem danh mục (kỳ vọng chỉ danh mục store C)"

# ---- PART2 (ảnh, lọc, combo, lô/sổ kho, xóa, đồng bộ) được nối từ m2_api_part2.sh
# ---- PART2: ảnh, lọc, combo, lô/sổ kho, xóa, đồng bộ, nhật ký, pairwise, race
SW=C:/Users/KETOAN~1/AppData/Local/Temp/claude/C--Users-KETOAN-PC-AndroidStudioProjects-POS-Application-Tax-reconciliation/1d62fb15-ded5-4729-9cb3-50dca0e74ebb/scratchpad
IMG=$SW/img
PSQL(){ docker exec postax-local-postgres psql -U postax_user -d postax_db -At -c "$1" 2>&1; }
upl(){ # product token file type -> CODE BODY
  local out; out=$(curl -s -w '\n%{http_code}' -X POST "$B/products/$1/images" -H "Authorization: Bearer $2" -F "file=@$3;type=$4")
  CODE=$(printf '%s' "$out" | tail -n1); BODY=$(printf '%s' "$out" | sed '$d')
}
echo "== IMG =="
mk "$A" "{\"name\":\"Anh QA $TS\",\"sku\":\"QA$TS-IMG\",\"selling_price\":1000}"; PIMG=$P
upl "$PIMG" "$A" "$IMG/small.jpg" image/jpeg; chk IMG-01 201 "" "tải ảnh JPEG lần đầu"; IMG1=$(jf image_id)
has '"is_primary": *true' && rec IMG-01b PASS "ảnh đầu là ảnh chính" || rec IMG-01b FAIL "ảnh đầu không là ảnh chính"
upl "$PIMG" "$A" "$IMG/tiny.webp" image/webp; chk IMG-10a 201 "" "tải ảnh WebP"; IMG_W=$(jf image_id)
upl "$PIMG" "$A" "$IMG/noise.png" image/png; chk IMG-10b 201 "" "tải ảnh PNG 7,7 MB (nén còn ~1,9 MB, dưới 2 MB)"
upl "$PIMG" "$A" "$IMG/small.jpg" image/jpeg; chk IMG-02a 201 "" "ảnh thứ 4"
upl "$PIMG" "$A" "$IMG/small.jpg" image/jpeg; chk IMG-02b 201 "" "ảnh thứ 5 (biên tối đa)"
upl "$PIMG" "$A" "$IMG/small.jpg" image/jpeg; chk IMG-02c 422 IMAGE_LIMIT_EXCEEDED "ảnh thứ 6 vượt giới hạn"
mk "$A" "{\"name\":\"Anh QA 2 $TS\",\"sku\":\"QA$TS-IMG2\",\"selling_price\":1000}"; PIMG2=$P
upl "$PIMG2" "$A" "$IMG/exact10.bin" application/octet-stream; chk IMG-04a 422 IMAGE_INVALID "tệp 10 MB đúng biên, không phải ảnh"
upl "$PIMG2" "$A" "$IMG/big11.bin" application/octet-stream; chk IMG-04b 413 IMAGE_TOO_LARGE "tệp 10 MB + 1 byte"
upl "$PIMG2" "$A" "$IMG/note.txt" text/plain; chk IMG-03a 422 IMAGE_INVALID "tệp văn bản"
upl "$PIMG2" "$A" "$IMG/tiny.gif" image/gif; chk IMG-03b 422 IMAGE_INVALID "GIF không thuộc JPEG/PNG/WebP"
upl "$PIMG2" "$ST" "$IMG/small.jpg" image/jpeg; chk IMG-09 403 PERMISSION_DENIED "STAFF tải ảnh (lại)"
req GET /products/$PIMG "$A"; PRIM=$(printf '%s' "$BODY" | grep -o '"id": *"[^"]*", *"url"' | head -1)
req DELETE "/products/$PIMG/images/$IMG1" "$A"; chk IMG-07a 204 "" "xóa ảnh chính"
req GET /products/$PIMG "$A"; has '"is_primary": *true' && rec IMG-07b PASS "ảnh còn lại được chọn làm ảnh chính" || rec IMG-07b FAIL "không có ảnh chính sau khi xóa ảnh chính"
req DELETE "/products/$PA/images/$IMG_W" "$A"; chk IMG-08 404 NOT_FOUND "xóa ảnh của sản phẩm khác (không thuộc)"
rec IMG-05 SKIP "ảnh còn >2 MB sau nén: không tạo được bằng ảnh thật (PNG 1600x1600 nén còn 1,9 MB); kiểm bằng unit test WB-07"

echo "== ISO extra =="
req POST /products "$CT" "{\"name\":\"Store C cung ma $TS\",\"sku\":\"QAC$TS-1\",\"barcode\":\"QA${TS}BC1\",\"selling_price\":1000}"; chk ISO-03 201 "" "store C dùng lại barcode của store A (cách ly theo cửa hàng)"
req GET "/products?limit=200" "$CT"; has "$PA" && rec ISO-04 FAIL "store C thấy sản phẩm store A trong danh sách" || rec ISO-04 PASS "danh sách store C không chứa sản phẩm store A"
req POST /products "$CT" "{\"name\":\"Combo C $TS\",\"sku\":\"QAC$TS-CB\",\"product_type\":\"COMBO\",\"selling_price\":1000}"; PCC=$(jf id)
req PUT /products/$PCC/combo "$CT" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1}]}"; chk ISO-05 422 COMBO_INVALID_COMPONENT "store C đặt thành phần là sản phẩm store A"

echo "== LST =="
req GET "/products?limit=201" "$A"; if [ "$CODE" = "400" ]; then rec LST-04a PASS "limit=201 bị từ chối 400"; else rec LST-04a FAIL "limit=201 HTTP $CODE (kỳ vọng 400 VALIDATION_FAILED)"; fi
req GET "/products?limit=0" "$A"; if [ "$CODE" = "400" ]; then rec LST-04b PASS "limit=0 bị từ chối 400"; else rec LST-04b FAIL "limit=0 HTTP $CODE (kỳ vọng 400)"; fi
req GET "/products?limit=200" "$A"; chk LST-04c 200 "" "limit=200 hợp lệ (biên trên)"
req GET "/products?q=CA%20PHE%20QA" "$A"; has "$PA" && rec LST-02 PASS "tìm theo tên không phân biệt hoa thường" || rec LST-02 FAIL "tìm theo tên không ra sản phẩm"
req GET "/products?q=QA$TS-G1" "$A"; has "$PA" && rec LST-03 PASS "tìm theo SKU" || rec LST-03 FAIL "tìm theo SKU không ra"
req GET "/products?q=%25" "$A"; t=$(jn total); [ "$t" = "0" ] && rec LST-02b PASS "ký tự % được escape (không khớp tất cả)" || rec LST-02b FAIL "% khớp $t sản phẩm"
req GET "/products?q=_" "$A"; t=$(jn total); [ "$t" = "0" ] && rec LST-02c PASS "ký tự _ được escape" || rec LST-02c FAIL "_ khớp $t sản phẩm"
req GET "/products?product_type=COMBO" "$A"; if has "$PMOUSE"; then rec LST-05 FAIL "lọc COMBO còn trả hàng GOODS"; else rec LST-05 PASS "lọc COMBO không trả hàng GOODS"; fi
req GET "/products?category_id=$CAT1" "$A"; has "$PA" && rec LST-07 PASS "lọc theo danh mục" || rec LST-07 FAIL "lọc theo danh mục không có sản phẩm PA"
req GET "/products?low_stock=true" "$A"; has "$PLOW" && rec LST-08a PASS "cảnh báo tồn thấp có PLOW (tồn 3 ≤ 5)" || rec LST-08a FAIL "thiếu PLOW trong low_stock"; has "$PMOUSE" && rec LST-08b FAIL "PMOUSE (min 0) xuất hiện trong low_stock" || rec LST-08b PASS "PMOUSE không cảnh báo"
req GET "/products?near_expiry=true" "$A"; has "$PEXP" && rec LST-09 PASS "cận hạn có PEXP (lô hết hạn 2026-11-10)" || rec LST-09 FAIL "thiếu PEXP trong near_expiry"
req GET "/products?product_type=FOO" "$A"; if [ "$CODE" = "400" ]; then rec EG-12 PASS "product_type sai bị từ chối 400"; else rec EG-12 FAIL "product_type=FOO HTTP $CODE (kỳ vọng 400)"; fi
req GET "/products?cursor=abc" "$A"; obs EG-10 "cursor không hợp lệ: HTTP $CODE $(ec)"
# phân trang đi hết
seen=0; cur=""; pages=0; ids=""
while :; do
  if [ -z "$cur" ]; then req GET "/products?limit=3" "$A"; else req GET "/products?limit=3&cursor=$cur" "$A"; fi
  pages=$((pages+1)); n=$(printf '%s' "$BODY" | grep -o '"sku": *"' | wc -l); seen=$((seen+n))
  nc=$(jf next_cursor); total=$(jn total)
  [ -z "$nc" ] && break; cur=$nc; [ $pages -gt 200 ] && break
done
[ "$seen" -ge "$total" ] && rec LST-10 PASS "đi hết $pages trang: $seen mục, total=$total" || rec LST-10 FAIL "đi $pages trang: $seen mục, total=$total"

echo "== COMBO =="
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1},{\"product_id\":\"$PKEY\",\"quantity\":1}]}"; chk CMB-01a 200 "" "combo chuột + bàn phím"
avail(){ printf '%s' "$BODY" | grep -o '"available_quantity": *[^,}]*' | head -1 | sed -E 's/.*: *//; s/"//g'; }
numeq(){ awk -v a="$1" -v b="$2" 'BEGIN{exit (a+0==b+0)?0:1}'; }
numeq "$(avail)" 3 && rec CMB-01 PASS "tồn khả dụng combo = min(3/1, 5/1) = 3" || rec CMB-01 FAIL "tồn khả dụng combo: $(avail)"
has '"purchase_price": *200000' && rec CMB-11a PASS "giá nhập combo = tổng thành phần (120000+80000)" || rec CMB-11a FAIL "giá nhập combo: $(printf '%s' "$BODY" | grep -o '"purchase_price": *[^,]*')"
req GET /products/$PC1 "$ST"; if has 'purchase_price\|average_cost'; then rec CMB-11b FAIL "STAFF thấy giá combo"; else rec CMB-11b PASS "STAFF không thấy giá nhập combo"; fi
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"$PC2\",\"quantity\":1}]}"; chk CMB-02 422 COMBO_INVALID_COMPONENT "lồng combo"; has nested_combo && rec CMB-02b PASS "reason=nested_combo" || rec CMB-02b FAIL "thiếu reason nested_combo"
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1},{\"product_id\":\"$PMOUSE\",\"quantity\":2}]}"; chk CMB-03 422 COMBO_INVALID_COMPONENT "thành phần trùng"; has duplicate && rec CMB-03b PASS "reason=duplicate" || rec CMB-03b FAIL "thiếu reason duplicate"
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"$PC1\",\"quantity\":1}]}"; chk CMB-04 422 COMBO_INVALID_COMPONENT "combo chứa chính nó"; has '"self"' && rec CMB-04b PASS "reason=self" || rec CMB-04b FAIL "thiếu reason self"
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"00000000-0000-7000-8000-00000000abcd\",\"quantity\":1}]}"; chk CMB-05 422 COMBO_INVALID_COMPONENT "thành phần không tồn tại"
req PUT /products/$PC1/combo "$A" "{\"components\":[]}"; chk CMB-06 400 VALIDATION_FAILED "danh sách thành phần rỗng"
mm=""; for i in $(seq 1 51); do mm="$mm{\"product_id\":\"$PMOUSE\",\"quantity\":1},"; done; mm=${mm%,}
req PUT /products/$PC1/combo "$A" "{\"components\":[$mm]}"; chk CMB-07a 400 VALIDATION_FAILED "51 thành phần (vượt tối đa 50)"
req PUT /products/$PA/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1}]}"; chk CMB-08 409 STATE_CONFLICT "đặt combo cho sản phẩm loại GOODS"
req PUT /products/$PC2/combo "$A" "{\"components\":[{\"product_id\":\"$PSRV\",\"quantity\":1}]}"; chk CMB-09a 200 "" "combo chỉ có dịch vụ"; has '"available_quantity": *null' && rec CMB-09 PASS "combo chỉ dịch vụ: tồn khả dụng không giới hạn (null)" || rec CMB-09 FAIL "combo dịch vụ: $(printf '%s' "$BODY" | grep -o '"available_quantity": *[^,]*')"
req PUT /products/$PC3/combo "$A" "{\"components\":[{\"product_id\":\"$PCMP\",\"quantity\":1}]}"; chk CMB-10a 200 "" "combo với thành phần tồn 0"; numeq "$(avail)" 0 && rec CMB-10 PASS "tồn khả dụng 0" || rec CMB-10 FAIL "tồn khả dụng: $(avail)"
req PUT /products/$PC4/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":0}]}"; chk CMB-14a 400 VALIDATION_FAILED "số lượng thành phần 0"
req PUT /products/$PC4/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":0.0005}]}"; chk CMB-14b 400 VALIDATION_FAILED "số lượng 0,0005 (quá 3 chữ số thập phân)"
req PUT /products/$PC4/combo "$A" "{\"components\":[{\"product_id\":\"$PMOUSE\",\"quantity\":1.5}]}"; chk CMB-14c 200 "" "số lượng 1,5"; numeq "$(avail)" 2 && rec CMB-14d PASS "floor(3 / 1,5) = 2" || rec CMB-14d FAIL "tồn khả dụng 1,5: $(avail)"
req DELETE /products/$PSRV "$A" ; rec DEL-SRV-pre OBS "xóa SERVICE PSRV đang là thành phần combo: HTTP $CODE $(ec)"
req PUT /products/$PC1/combo "$A" "{\"components\":[{\"product_id\":\"$PKEY\",\"quantity\":2}]}"; chk CMB-13a 200 "" "thay toàn bộ thành phần"; numeq "$(avail)" 2 && rec CMB-13 PASS "thay thế hoàn toàn: floor(5/2) = 2" || rec CMB-13 FAIL "sau thay thế: $(avail)"
req GET /products/$PC1 "$A"; c=$(printf '%s' "$BODY" | grep -o '"product_id"' | wc -l); [ "$c" -eq 1 ] && rec CMB-13b PASS "chỉ còn 1 thành phần sau thay thế" || rec CMB-13b FAIL "số thành phần: $c"

echo "== LED =="
req GET /products/$PMOUSE/stock-movements "$M"; chk LED-01 200 "" "MANAGER xem sổ kho"; has balance_after && rec LED-01b PASS "có balance_after" || rec LED-01b FAIL "thiếu balance_after"
req GET "/products/$PMOUSE/stock-movements?from=2026-10-30&to=2026-10-01" "$A"; chk LED-02 400 VALIDATION_FAILED "từ ngày > đến ngày"
req GET "/products/$PMOUSE/stock-movements?from=2026-10-27&to=2026-10-27" "$A"; chk LED-02b 200 "" "từ = đến (một ngày)"
req GET "/products/$PMOUSE/stock-movements?movement_type=ZZZ" "$A"; has '"total": *0' && rec LED-03 PASS "lọc loại không tồn tại trả 0 dòng" || rec LED-03 FAIL "lọc loại trả dòng: $(jn total)"
req GET /products/$PMOUSE/stock-movements "$A"
sum=$(printf '%s' "$BODY" | grep -o '"quantity": *"[^"]*"' | sed -E 's/.*"([^"]*)"$/\1/' | awk '{s+=$1} END{print s+0}')
req GET /products/$PMOUSE "$A"; stk=$(printf '%s' "$BODY" | grep -o '"stock_quantity": *"[^"]*"' | head -1 | sed -E 's/.*"([^"]*)"$/\1/')
awk -v a="$sum" -v b="$stk" 'BEGIN{exit (a-b<0.0001 && b-a<0.0001)?0:1}' && rec LED-04 PASS "I-01: tổng sổ kho $sum = tồn $stk" || rec LED-04 FAIL "I-01: tổng sổ kho $sum khác tồn $stk"
req GET /products/$PMOUSE/stock-movements "$A"; has '"unit_cost": *120000' && rec LED-05 PASS "giá vốn đơn vị dòng nhập = 120000" || rec LED-05 FAIL "unit_cost: $(printf '%s' "$BODY" | grep -o '"unit_cost": *[0-9]*' | head -1)"
req GET /products/$PEXP/batches "$A"; first=$(printf '%s' "$BODY" | grep -o '"batch_code": *"[^"]*"' | head -1); if printf '%s' "$first" | grep -q LOT1; then rec LED-06 PASS "lô sắp theo hạn: LOT1 (2026-11-10) trước"; else rec LED-06 FAIL "thứ tự lô: $(printf '%s' "$BODY" | grep -o '"batch_code": *"[^"]*"' | tr '\n' ' ')"; fi
req GET /products/$PMOUSE/batches "$A"; if printf '%s' "$BODY" | grep -q '"data": \[\]'; then rec LED-07 PASS "hàng không hạn dùng không có lô"; else rec LED-07 FAIL "hàng không hạn có lô"; fi
req GET /products/$PEXP/batches "$A"; rec LED-06b OBS "lô PEXP: $(printf '%s' "$BODY" | grep -o '"expiry_date": *"[^"]*"' | tr '\n' ' ')"
rcpt_code=$RSRV_CODE; if [ "$rcpt_code" = "422" ] || [ "$rcpt_code" = "400" ]; then rec LED-08 PASS "nhập dịch vụ bị từ chối ($rcpt_code)"; else rec LED-08 FAIL "nhập dịch vụ không bị chặn ($rcpt_code)"; fi

echo "== DEL =="
req DELETE /products/$PDEL "$A"; chk DEL-01 422 PRODUCT_HAS_STOCK "xóa sản phẩm còn tồn"
T2=$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)
req DELETE /products/$PDEL0 "$A" ; chk DEL-02a 204 "" "xóa sản phẩm tồn 0"
req GET /products/$PDEL0 "$A"; chk DEL-02b 404 NOT_FOUND "xem lại sản phẩm đã xóa"
req GET "/products/by-barcode/QA${TS}DL0" "$ST"; chk BC-04 404 NOT_FOUND "quét mã của sản phẩm đã xóa"
req GET "/products?limit=200" "$A"; has "$PDEL0" && rec DEL-02c FAIL "sản phẩm đã xóa còn trong danh sách" || rec DEL-02c PASS "danh sách không có sản phẩm đã xóa"
req GET "/products?limit=200&include_deleted=true" "$ST"; has "$PDEL0" && rec EG-09 OBS "STAFF dùng include_deleted=true thấy sản phẩm đã xóa (tham số không kiểm quyền)" || rec EG-09 OBS "include_deleted không trả sản phẩm đã xóa"
req PATCH /products/$PDEL0 "$A" "{\"name\":\"sua khi xoa\"}"; chk DEL-02d 404 NOT_FOUND "sửa sản phẩm đã xóa"
req POST /products "$A" "{\"name\":\"Bo combo test $TS\",\"sku\":\"QA$TS-BO\",\"product_type\":\"COMBO\",\"selling_price\":1000}"; PBO=$(jf id)
req PUT /products/$PBO/combo "$A" "{\"components\":[{\"product_id\":\"$PCMP\",\"quantity\":1}]}"; chk DEL-03a 200 "" "gắn PCMP vào combo thứ hai"
req DELETE /products/$PCMP "$A"; chk DEL-03b 409 STATE_CONFLICT "xóa thành phần đang nằm trong combo (tồn 0)"
# khôi phục + trùng mã sau xóa
req POST /products "$A" "{\"name\":\"Khoi phuc $TS\",\"sku\":\"QA$TS-DL3\",\"barcode\":\"QA${TS}DL3\",\"selling_price\":1000}"; PDL3=$(jf id)
req DELETE /products/$PDL3 "$A"; chk DEL-04x 204 "" "xóa mềm sản phẩm DL3"
req POST /products "$A" "{\"name\":\"Tai su dung ma $TS\",\"sku\":\"QA$TS-DL3\",\"barcode\":\"QA${TS}DL3\",\"selling_price\":1000}"; chk EG-06 201 "" "tạo mới cùng SKU/barcode của sản phẩm đã xóa mềm (BR-PRD-04 chỉ xét chưa xóa)"
req POST /products/$PDL3/restore "$A" ""; chk DEL-05 409 SKU_ALREADY_USED "khôi phục khi SKU đã bị dùng"
req POST /products "$A" "{\"name\":\"Tim lai $TS\",\"sku\":\"QA$TS-DL4\",\"barcode\":\"QA${TS}DL4\",\"selling_price\":1000}"; PDL4=$(jf id)
req DELETE /products/$PDL4 "$A"; req POST /products/$PDL4/restore "$A" ""; chk DEL-04 200 "" "khôi phục sản phẩm đã xóa (không trùng mã)"

echo "== PAIRWISE =="
pw=1
for ptype in GOODS SERVICE COMBO; do for tw in true false; do for te in true false; do
  dw=0; [ "$tw" = true ] && dw=30
  body="{\"name\":\"PW $ptype $tw $te $TS\",\"sku\":\"QA$TS-PW$pw\",\"product_type\":\"$ptype\",\"selling_price\":1000,\"track_warranty\":$tw,\"warranty_days\":$dw,\"track_expiry\":$te}"
  req POST /products "$A" "$body"; id=$(printf '%02d' $pw)
  if [ "$ptype" = GOODS ] || { [ "$tw" = false ] && [ "$te" = false ]; }; then exp=201; else exp=400; fi
  if [ "$CODE" = "$exp" ]; then rec PW-$id PASS "$ptype bảo hành=$tw hạn=$te -> $CODE"; else rec PW-$id FAIL "$ptype bảo hành=$tw hạn=$te -> $CODE (kỳ vọng $exp)"; fi
  pw=$((pw+1))
done; done; done

echo "== SYN =="
req GET /sync/catalog "$A"; T1=$(jf server_time); chk SYN-01 200 "" "đồng bộ toàn bộ (ADMIN)"
has "$PA" && rec SYN-01b PASS "có sản phẩm PA" || rec SYN-01b FAIL "thiếu PA"
has '"purchase_price"\|"average_cost"\|"stock_quantity"' && rec SYN-01c FAIL "đồng bộ chứa giá nhập/giá vốn/tồn" || rec SYN-01c PASS "đồng bộ không chứa giá nhập, giá vốn, tồn"
has '"components"' && rec SYN-08 PASS "combo có thành phần trong đồng bộ"
req GET /sync/catalog "$ST"; if has '"purchase_price"\|"average_cost"\|"stock_quantity"'; then rec ACL-12 FAIL "STAFF sync chứa giá/tồn"; else rec ACL-12 PASS "STAFF sync không có giá nhập/giá vốn/tồn"; fi
req GET /sync/catalog; anon GET "/sync/catalog"; chk ACL-12b 401 "" "đồng bộ không token"
req PATCH /products/$PMOUSE "$A" "{\"selling_price\":210000}"; chk SYN-02a 200 "" "đổi giá chuột sau mốc T1"
req GET "/sync/catalog?updated_since=$T1" "$A"; chk SYN-02b 200 "" "đồng bộ tăng dần"
has "$PMOUSE" && rec SYN-02c PASS "delta có sản phẩm đổi giá" || rec SYN-02c FAIL "delta thiếu PMOUSE"
has "$PKEY" && rec SYN-02d OBS "delta có cả PKEY (đổi sau T1 hoặc do so sánh >=)" || rec SYN-02d PASS "delta không có sản phẩm không đổi (PKEY)"
req GET "/sync/catalog?updated_since=abc" "$A"; obs SYN-03a "updated_since sai định dạng: HTTP $CODE $(ec)"
req GET "/sync/catalog?updated_since=2000-01-01T00:00:00" "$A"; chk SYN-03b 200 "" "updated_since không có múi giờ"
req PATCH /products/$PKEY "$A" "{\"business_status\":\"STOP_SELLING\"}"
req GET "/sync/catalog?updated_since=$T1" "$A"; has "$PKEY" && rec SYN-04a PASS "ngừng bán xuất hiện trong danh sách đã xóa/ngừng" || rec SYN-04a FAIL "PKEY (ngừng bán) không nằm trong delta"
req GET "/sync/catalog?updated_since=$T2" "$A"; has "$PDEL0" && rec SYN-04b PASS "sản phẩm đã xóa xuất hiện trong danh sách đã xóa" || rec SYN-04b FAIL "PDEL0 không có trong danh sách đã xóa"
req GET /products/$PKEY "$A"; has STOP_SELLING && rec SYN-04c PASS "ngừng bán vẫn xem được chi tiết (BR-PRD-08)" || rec SYN-04c FAIL "ngừng bán không xem được"
req GET "/products/by-barcode/QA${TS}KEY" "$ST"; if [ "$CODE" = 200 ] && has "\"business_status\": *\"STOP_SELLING\""; then rec BC-06 PASS "O-04 by-barcode tra san pham STOP_SELLING kem business_status"; else rec BC-06 FAIL "O-04 by-barcode ngung ban: HTTP $CODE"; fi
req PATCH /products/$PKEY "$A" "{\"business_status\":\"ON_SALE\"}"
req POST /categories "$A" "{\"name\":\"QA M2 Cat xoa sync $TS\"}"; CATX=$(jf id)
req GET /sync/catalog "$A"; T4=$(jf server_time)
req DELETE /categories/$CATX "$A"
req GET "/sync/catalog?updated_since=$T4" "$A"; has "$CATX" && rec SYN-05 PASS "danh mục đã xóa nằm trong deleted_category_ids" || rec SYN-05 FAIL "danh mục đã xóa không có trong đồng bộ"
req GET /sync/catalog "$CT"; has "$PA" && rec SYN-07 FAIL "store C đồng bộ thấy sản phẩm store A" || rec SYN-07 PASS "đồng bộ store C không có sản phẩm store A"

echo "== PRICE LOG =="
n1=$(PSQL "select count(*) from audit_logs where target_id='$PA' and function_module='PRODUCT' and action_type='UPDATE' and changes_summary like '%selling_price%'")
n2=$(PSQL "select count(*) from audit_logs where target_id='$PA' and function_module='PRODUCT' and action_type='UPDATE' and changes_summary like '%purchase_price%'")
echo "audit selling rows=$n1 purchase rows=$n2"
[ "$n1" -ge 1 ] && rec PRC-01 PASS "có nhật ký đổi giá bán: $n1 dòng" || rec PRC-01 FAIL "không có nhật ký đổi giá bán"
[ "$n2" -ge 1 ] && rec PRC-02 PASS "có nhật ký đổi giá nhập: $n2 dòng" || rec PRC-02 FAIL "không có nhật ký đổi giá nhập"
PSQL "select changes_summary from audit_logs where target_id='$PA' and function_module='PRODUCT' and action_type='UPDATE' order by id desc limit 2" | sed 's/^/  log: /'
req GET /products/$PA "$A"; has '"average_cost": *100000' && rec PRC-02b PASS "đổi giá nhập không đổi giá vốn bình quân (100000)" || rec PRC-02b FAIL "average_cost: $(printf '%s' "$BODY" | grep -o '"average_cost": *[0-9]*')"
req PATCH /products/$PA "$A" "{\"selling_price\":160000}"; m1=$(PSQL "select count(*) from audit_logs where target_id='$PA' and action_type='UPDATE'")
req PATCH /products/$PA "$A" "{\"selling_price\":160000}"; m2=$(PSQL "select count(*) from audit_logs where target_id='$PA' and action_type='UPDATE'")
[ "$m1" = "$m2" ] && rec PRC-03b PASS "PATCH cùng giá không ghi thêm nhật ký" || rec PRC-03b FAIL "PATCH cùng giá ghi thêm nhật ký ($m1 -> $m2)"

echo "== RACE =="
rb="QA${TS}RACE"
for i in 1 2; do ( req POST /products "$A" "{\"name\":\"Race $i $TS\",\"sku\":\"QA$TS-R$i\",\"barcode\":\"$rb\",\"selling_price\":1000}"; echo "$CODE" > "$S/race_$i.code" ) & done; wait
r1=$(cat "$S/race_1.code"); r2=$(cat "$S/race_2.code")
if { [ "$r1" = 201 ] && [ "$r2" = 409 ]; } || { [ "$r1" = 409 ] && [ "$r2" = 201 ]; }; then rec EG-05 PASS "tạo song song cùng barcode: $r1 / $r2"; else rec EG-05 FAIL "tạo song song cùng barcode: $r1 / $r2"; fi
n=$(PSQL "select count(*) from products where store_id=(select store_id from products where id='$PA') and barcode='$rb' and is_deleted=false"); [ "$n" = "1" ] && rec EG-05b PASS "DB chỉ 1 bản ghi cùng barcode" || rec EG-05b FAIL "DB có $n bản ghi cùng barcode"

# ---- ghi mã tạo ra
{
  echo "TS=$TS"; echo "CAT1=$CAT1"; echo "CAT_E=$CAT_E"; echo "SUP=$SUP"; echo "PA=$PA"; echo "PMOUSE=$PMOUSE"; echo "PKEY=$PKEY"
  echo "PLOW=$PLOW"; echo "PEXP=$PEXP"; echo "PNEXP=$PNEXP"; echo "PSRV=$PSRV"; echo "PCMP=$PCMP"; echo "PTYPE=$PTYPE"
  echo "PDEL=$PDEL"; echo "PDEL0=$PDEL0"; echo "PC1=$PC1"; echo "PC2=$PC2"; echo "PC3=$PC3"; echo "PC4=$PC4"; echo "PIMG=$PIMG"; echo "PIMG2=$PIMG2"
  echo "CSTORE_ID=$CSTORE_ID"; echo "RP1=$RP1"; echo "PCC=$PCC"; echo "PBO=$PBO"; echo "PDL3=$PDL3"; echo "PDL4=$PDL4"; echo "CATX=$CATX"
} > "$IDS"
echo "DONE ids=$IDS results=$RES"
