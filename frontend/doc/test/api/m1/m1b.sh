source "$TMPDIR/qa/lib.sh"
S=20261027; PW=QaTest2026Pass; INIT=QaInit2026Pass; NEW=QaNew2026Pass
uuid() { powershell -NoProfile -Command "[guid]::NewGuid().ToString()" | tr -d '\r'; }
TOKA=$(cat tokA.txt)
req POST /auth/login "" "{\"email\":\"qa-test-$S-owner@example.com\",\"password\":\"$PW\"}"; OWNID=$(echo "$BODY_OUT" | grep -o '"user": *{[^}]*"id": *"[^"]*"' | grep -o '"id": *"[^"]*"' | tail -1 | sed 's/.*"\([^"]*\)"$/\1/'); TOKA=$(jget access_token); echo "$TOKA" > tokA.txt
MGRID=$(grep MGR= ids.txt | cut -d= -f2); STF=$(grep '^STF=' ids.txt | cut -d= -f2); LCK=$(grep LCK= ids.txt | cut -d= -f2)
CASH0=$(echo "$BODY_OUT" | head -c 0)
# --- accounts
req POST /accounts "$TOKA" '{"name":"QA Quy phu","account_type":"CASH","opening_balance":5000000}'; check TC-M1-ACC-02 201 "" "create CASH with opening 5,000,000"; QCASH=$(jget id); echo "QCASH=$QCASH" >> ids.txt; echo "current_balance: $(echo "$BODY_OUT" | grep -o '"current_balance": *[0-9.-]*')"
req GET "/accounts/$QCASH/transactions" "$TOKA" ""; check TC-M1-ACC-11a 200 "" "tx list after opening"; echo "$BODY_OUT" | grep -o '"txn_type": *"[A-Z_]*"\|"type": *"[A-Z_]*"' | head -3
req POST /accounts "$TOKA" '{"name":"QA Ngan hang","account_type":"BANK","bank_code":"VCB","bank_name":"Vietcombank","account_number":"9999000111","account_holder":"QA TEST"}'; check TC-M1-ACC-03 201 "" "create BANK"; QBANK=$(jget id); echo "QBANK=$QBANK" >> ids.txt
req POST /accounts "$TOKA" '{"name":"QA Ngan hang 2","account_type":"BANK","bank_code":"VCB","bank_name":"Vietcombank","account_number":"9999000111","account_holder":"QA TEST"}'; check TC-M1-ACC-04 409 BANK_ACCOUNT_DUPLICATE "same bankCode+accountNumber"
req POST /accounts "$TOKA" '{"name":"QA Ngan hang thieu","account_type":"BANK","account_number":"9999000222"}'; check TC-M1-ACC-03b 422 "" "BANK without bank_code (expect validation)"; echo "  [note] got $CODE $(ecode)"
req POST "/accounts/$QCASH/adjust" "$TOKA" "{\"id\":\"$(uuid)\",\"actual_balance\":4900000,\"reason\":\"Kiem quy cuoi ngay QA\"}"; check TC-M1-ACC-06 201 "" "adjust 5,000,000 -> 4,900,000"
req POST "/accounts/$QCASH/adjust" "$TOKA" "{\"id\":\"$(uuid)\",\"actual_balance\":4900000,\"reason\":\"khong doi\"}"; check TC-M1-ACC-07 409 STATE_CONFLICT "adjust with same balance"
req POST /accounts/transfer "$TOKA" "{\"id\":\"$(uuid)\",\"from_account_id\":\"$QCASH\",\"to_account_id\":\"$QBANK\",\"amount\":2000000,\"note\":\"QA chuyen quy\"}"; check TC-M1-ACC-08 201 "" "transfer 2,000,000 cash->bank"
req POST /accounts/transfer "$TOKA" "{\"id\":\"$(uuid)\",\"from_account_id\":\"$QCASH\",\"to_account_id\":\"$QCASH\",\"amount\":1000}"; check TC-M1-ACC-09a 422 ACCOUNT_SAME_TRANSFER "same account"
req POST /accounts/transfer "$TOKA" "{\"id\":\"$(uuid)\",\"from_account_id\":\"$QCASH\",\"to_account_id\":\"$QBANK\",\"amount\":99999999}"; check TC-M1-ACC-09b 422 ACCOUNT_BALANCE_INSUFFICIENT "over balance"
req POST /accounts/transfer "$TOKA" "{\"id\":\"$(uuid)\",\"from_account_id\":\"$QCASH\",\"to_account_id\":\"$QBANK\",\"amount\":0}"; check TC-M1-ACC-09c 422 "" "amount 0"; echo "  [note] got $CODE $(ecode)"
req POST /accounts/transfer "$TOKA" "{\"id\":\"$(uuid)\",\"from_account_id\":\"$QCASH\",\"to_account_id\":\"$QBANK\",\"amount\":1}"; check TC-M1-ACC-10a 201 "" "transfer 1 VND boundary"
req POST "/accounts/$QCASH/close" "$TOKA" ""; check TC-M1-ACC-05 422 ACCOUNT_NOT_EMPTY "close with balance"
req GET "/accounts/summary" "$TOKA" ""; check TC-M1-ACC-12 200 "" "summary"; echo "  $(echo "$BODY_OUT" | head -c 400)"
req GET "/accounts/$QCASH/transactions" "$TOKA" ""; cp "$OUT" tx_qcash.json; echo "  tx sum check: amounts=$(echo "$BODY_OUT" | grep -o '"amount": *-\?[0-9.]*' | tr '\n' ' ')"
# --- ISOLATION (store B)
req POST /auth/login "" '{"email":"qa-test-20261027-ownerb@example.com","password":"QaTest2026Pass"}'; TOKB=$(jget access_token)
req GET "/accounts/$QCASH" "$TOKB" ""; check TC-M1-ISO-01 404 NOT_FOUND "store B reads store A account"
req PATCH "/accounts/$QCASH" "$TOKB" '{"name":"hack"}'; check TC-M1-ISO-02 404 NOT_FOUND "store B patches store A account"
req GET "/users/$STF" "$TOKB" ""; check TC-M1-ISO-03 404 NOT_FOUND "store B reads store A user"
req POST /users "$TOKB" '{"full_name":"QA Staff B","email":"qa-test-20261027-stfb@example.com","username":"qa-stf-20261027","role":"STAFF","password":"QaInit2026Pass"}'; check TC-M1-ISO-04 201 "" "same username in store B allowed"
# --- PROTECTED ADMIN
req POST "/users/$OWNID/lock" "$TOKA" '{"reason":"self"}'; check TC-M1-USR-09 422 STAFF_PROTECTED "lock self/ADMIN"
req DELETE "/users/$OWNID" "$TOKA" ""; check TC-M1-USR-10 422 STAFF_PROTECTED "delete ADMIN"
req PATCH "/users/$OWNID" "$TOKA" '{"role":"STAFF"}'; check TC-M1-USR-11 422 STAFF_PROTECTED "demote ADMIN"
# --- LOCKOUT on LCK (5 wrong tries)
for i in 1 2 3 4 5; do req POST /auth/login "" "{\"email\":\"qa-test-$S-lck@example.com\",\"password\":\"Wrong${i}Pass\"}"; echo "  wrong#$i http=$CODE code=$(ecode)"; done
req POST /auth/login "" "{\"email\":\"qa-test-$S-lck@example.com\",\"password\":\"$INIT\"}"; check TC-M1-LCK-01 403 AUTH_ACCOUNT_LOCKED "correct pw during temp lock"
# --- ADMIN unlock LCK
req POST "/users/$LCK/unlock" "$TOKA" ""; check TC-M1-LCK-03 200 "" "admin unlock"
req POST /auth/login "" "{\"email\":\"qa-test-$S-lck@example.com\",\"password\":\"$INIT\"}"; check TC-M1-LCK-04 200 "" "login after unlock"
# --- ADMIN LOCK STF (revocation)
req POST /auth/login "" "{\"email\":\"qa-test-$S-stf@example.com\",\"password\":\"$NEW\"}"; TOKS=$(jget access_token); check TC-M1-USR-07a 200 "" "STF login"
req POST "/users/$STF/lock" "$TOKA" '{"reason":"QA test"}'; check TC-M1-USR-07 200 "" "admin lock STF"
req GET /auth/me "$TOKS" ""; check TC-M1-USR-08b 401 AUTH_TOKEN_REVOKED "STF old token after lock (or 403 LOCKED)"; echo "  [note] got $CODE $(ecode)"
req POST /auth/login "" "{\"email\":\"qa-test-$S-stf@example.com\",\"password\":\"$NEW\"}"; check TC-M1-USR-08c 403 AUTH_ACCOUNT_LOCKED "login locked user"
req POST "/users/$STF/unlock" "$TOKA" ""; check TC-M1-USR-08d 200 "" "unlock STF"
