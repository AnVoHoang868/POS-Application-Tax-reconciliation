source "$TMPDIR/qa/lib.sh"
S=20261027; PW=QaTest2026Pass; INIT=QaInit2026Pass; NEW=QaNew2026Pass
OWN=qa-test-$S-owner@example.com
uuid() { cat /proc/sys/kernel/random/uuid; }
# --- AUTH
req POST /auth/register-store "" "{\"store_name\":\"dup\",\"admin_name\":\"QA Dup\",\"email\":\"$OWN\",\"password\":\"$PW\"}"; check TC-M1-AUTH-01 409 EMAIL_ALREADY_USED "dup email register"
req POST /auth/register-store "" "{\"store_name\":\"w\",\"admin_name\":\"QA W\",\"email\":\"qa-test-$S-w1@example.com\",\"password\":\"Abcdef1\"}"; check TC-M1-AUTH-05 400 PASSWORD_WEAK "7 chars"
req POST /auth/register-store "" "{\"store_name\":\"w\",\"admin_name\":\"QA W\",\"email\":\"qa-test-$S-w2@example.com\",\"password\":\"abcdefg1\"}"; check TC-M1-AUTH-06 400 PASSWORD_WEAK "no uppercase"
req POST /auth/register-store "" "{\"store_name\":\"w\",\"admin_name\":\"QA W\",\"email\":\"qa-test-$S-w3@example.com\",\"password\":\"Abcdefgh\"}"; check TC-M1-AUTH-07 400 PASSWORD_WEAK "no digit"
req POST /auth/login "" "{\"email\":\"$OWN\",\"password\":\"WrongPass1\"}"; check TC-M1-AUTH-09 401 AUTH_INVALID_CREDENTIALS "wrong pw"
req POST /auth/login "" "{\"email\":\"nobody-$S@example.com\",\"password\":\"WrongPass1\"}"; check TC-M1-AUTH-10 401 AUTH_INVALID_CREDENTIALS "unknown email same code"
req GET /auth/me "" ""; check TC-M1-AUTH-11 401 AUTH_TOKEN_INVALID "no token"
req GET /auth/me "abc.def.ghi" ""; check TC-M1-AUTH-12 401 AUTH_TOKEN_INVALID "bad token"
req POST /auth/login "" "{\"email\":\"$OWN\",\"password\":\"$PW\"}"; check TC-M1-AUTH-13 200 "" "owner login"
TOKA=$(jget access_token); echo "$TOKA" > tokA.txt
req GET /auth/me "$TOKA" ""; check TC-M1-AUTH-14 200 "" "owner me"; echo "$BODY_OUT" | grep -o '"permissions"' | head -1 >/dev/null
req POST /auth/login "" "{\"email\":\"$OWN\",\"password\":\"$PW\"}" ; 
# --- STAFF CREATION (ADMIN)
req POST /users "$TOKA" "{\"full_name\":\"QA Manager\",\"email\":\"qa-test-$S-mgr@example.com\",\"username\":\"qa-mgr-$S\",\"role\":\"MANAGER\",\"password\":\"$INIT\"}"; check TC-M1-USR-01 201 "" "create MANAGER"; MGR=$(jget id); echo "MGR=$MGR" >> ids.txt; echo "mustChange: $(echo "$BODY_OUT" | grep -o '"must_change_password": *true' | head -1)"
req POST /users "$TOKA" "{\"full_name\":\"QA Staff\",\"email\":\"qa-test-$S-stf@example.com\",\"username\":\"qa-stf-$S\",\"role\":\"STAFF\",\"password\":\"$INIT\"}"; check TC-M1-USR-01b 201 "" "create STAFF"; STF=$(jget id); echo "STF=$STF" >> ids.txt
req POST /users "$TOKA" "{\"full_name\":\"QA Lock\",\"email\":\"qa-test-$S-lck@example.com\",\"username\":\"qa-lck-$S\",\"role\":\"STAFF\",\"password\":\"$INIT\"}"; check TC-M1-USR-01c 201 "" "create STAFF for lock test"; LCK=$(jget id); echo "LCK=$LCK" >> ids.txt
req POST /users "$TOKA" "{\"full_name\":\"QA Dup\",\"email\":\"qa-test-$S-stf@example.com\",\"username\":\"qa-dup-$S\",\"role\":\"STAFF\",\"password\":\"$INIT\"}"; check TC-M1-USR-02 409 EMAIL_ALREADY_USED "dup email in staff"
req POST /users "$TOKA" "{\"full_name\":\"QA Dup\",\"email\":\"qa-test-$S-dup@example.com\",\"username\":\"qa-stf-$S\",\"role\":\"STAFF\",\"password\":\"$INIT\"}"; check TC-M1-USR-03 409 USERNAME_ALREADY_USED "dup username same store"
req POST /users "$TOKA" "{\"full_name\":\"QA Weak\",\"email\":\"qa-test-$S-weak@example.com\",\"username\":\"qa-weak-$S\",\"role\":\"STAFF\",\"password\":\"short\"}"; check TC-M1-USR-04 400 PASSWORD_WEAK "weak init pw"
req GET /users "$TOKA" ""; check TC-M1-USR-05 200 "" "list users (ADMIN)"
# --- STAFF first login, must change password
req POST /auth/login "" "{\"email\":\"qa-test-$S-stf@example.com\",\"password\":\"$INIT\"}"; check TC-M1-USR-06a 200 "" "staff first login"; TOKS0=$(jget access_token); echo "must_change(login)=$(echo "$BODY_OUT" | grep -o '"must_change_password": *true' | head -1)"
req GET /accounts "$TOKS0" ""; check TC-M1-USR-06 403 AUTH_MUST_CHANGE_PASSWORD "STAFF before change pw"
req GET /auth/me "$TOKS0" ""; check TC-M1-USR-06b 200 "" "me allowed before change"
req POST /auth/change-password "$TOKS0" "{\"current_password\":\"$INIT\",\"new_password\":\"$NEW\"}"; check TC-M1-AUTH-08a 200 "" "change pw"; TOKS1=$(jget access_token)
req GET /auth/me "$TOKS0" ""; check TC-M1-AUTH-08 401 AUTH_TOKEN_REVOKED "old token after change pw"
req GET /accounts "$TOKS1" ""; check TC-M1-PERM-01 403 PERMISSION_DENIED "STAFF GET /accounts"
req POST /accounts "$TOKS1" "{\"name\":\"x\",\"account_type\":\"CASH\"}"; check TC-M1-PERM-02 403 PERMISSION_DENIED "STAFF POST /accounts"
req POST /accounts/transfer "$TOKS1" "{\"id\":\"$(uuid)\",\"from_account_id\":\"00000000-0000-0000-0000-000000000000\",\"to_account_id\":\"00000000-0000-0000-0000-000000000001\",\"amount\":1000}"; check TC-M1-PERM-03 403 PERMISSION_DENIED "STAFF transfer"
req PATCH /store "$TOKS1" "{\"name\":\"hack\"}"; check TC-M1-PERM-04 403 PERMISSION_DENIED "STAFF PATCH store"
req GET /store "$TOKS1" ""; check TC-M1-PERM-05 200 "" "STAFF GET store"
# --- MANAGER
req POST /auth/login "" "{\"email\":\"qa-test-$S-mgr@example.com\",\"password\":\"$INIT\"}"; TOKM0=$(jget access_token)
req POST /auth/change-password "$TOKM0" "{\"current_password\":\"$INIT\",\"new_password\":\"$NEW\"}"; check TC-M1-AUTH-08m 200 "" "mgr change pw"; TOKM=$(jget access_token)
req GET /accounts "$TOKM" ""; check TC-M1-PERM-06 200 "" "MANAGER GET /accounts (view)"
req POST /accounts "$TOKM" "{\"name\":\"x\",\"account_type\":\"CASH\"}"; check TC-M1-PERM-07 403 PERMISSION_DENIED "MANAGER POST /accounts"
req GET /accounts/summary "$TOKM" ""; check TC-M1-PERM-08 200 "" "MANAGER summary"
req GET /users "$TOKM" ""; check TC-M1-PERM-09 403 PERMISSION_DENIED "MANAGER list users (user.manage ADMIN only)"
# --- ACCOUNTS (ADMIN)
req GET /accounts "$TOKA" ""; check TC-M1-ACC-01 200 "" "ADMIN list"; echo "$BODY_OUT" | head -c 600; echo
