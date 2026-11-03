-- Bat bien M10 (doi soat ngan hang bang nhap sao ke) tren cac cua hang QA M10 (ten bat dau 'qa-test-m10').
-- Moi dong: ten bat bien | so vi pham (0 = dat) | tong so doi tuong duoc kiem
-- Chay: docker exec -i postax-local-postgres psql -U postax_user -d <db_test> < invariants.sql
-- Bo test (test_m10_import_write.py) chay lai chinh tep nay cho tung cua hang bang cach thay dieu kien o dong WITH.
WITH st AS (SELECT id FROM stores WHERE name LIKE 'qa-test-m10%')
SELECT 'I-M10-a1 moi giao dich CREDIT co dung 1 ket qua doi soat' AS inv,
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.transaction_type = 'CREDIT'
     AND (SELECT count(*) FROM reconciliations r WHERE r.bank_transaction_id = t.id) <> 1),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.transaction_type = 'CREDIT')
UNION ALL SELECT 'I-M10-a2 giao dich DEBIT khong co ket qua doi soat',
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.transaction_type = 'DEBIT'
     AND EXISTS (SELECT 1 FROM reconciliations r WHERE r.bank_transaction_id = t.id)),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.transaction_type = 'DEBIT')
UNION ALL SELECT 'I-M10-7 V1 khong co ket qua DUPLICATE',
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.result = 'DUPLICATE'),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-2 (account_id, source_transaction_id) duy nhat',
  (SELECT count(*) FROM (SELECT 1 FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st)
     GROUP BY t.account_id, t.source_transaction_id HAVING count(*) > 1) x),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-5 mot khoan chi duoc chot boi mot giao dich ngan hang',
  (SELECT count(*) FROM (SELECT 1 FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st)
     AND r.result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED') GROUP BY r.payment_id HAVING count(*) > 1) x),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st)
     AND r.result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED'))
-- Lech ADR 6.4 (I-M10-b): OVERPAID tren khoan da xac nhan TAY (BR-M10-14, AC-M10-3) hop le, nen OVERPAID cho phep ca MANUAL.
UNION ALL SELECT 'I-M10-b MATCHED co khoan CONFIRMED+BANK_MATCH; OVERPAID co khoan CONFIRMED+BANK_MATCH/MANUAL (hoac REFUNDED)',
  (SELECT count(*) FROM reconciliations r JOIN invoice_payments p ON p.id = r.payment_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.result IN ('MATCHED','OVERPAID')
       AND NOT ((p.status = 'CONFIRMED' AND (p.confirmation_source = 'BANK_MATCH'
                                             OR (r.result = 'OVERPAID' AND p.confirmation_source = 'MANUAL')))
                OR p.status = 'REFUNDED')),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.result IN ('MATCHED','OVERPAID'))
UNION ALL SELECT 'I-M10-b2 MANUAL_CONFIRMED co khoan CONFIRMED + MANUAL (hoac REFUNDED)',
  (SELECT count(*) FROM reconciliations r JOIN invoice_payments p ON p.id = r.payment_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.result = 'MANUAL_CONFIRMED'
       AND NOT ((p.status = 'CONFIRMED' AND p.confirmation_source = 'MANUAL') OR p.status = 'REFUNDED')),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.result = 'MANUAL_CONFIRMED')
UNION ALL SELECT 'I-M10-c MATCHED/OVERPAID (khoan BANK_MATCH) sinh dung 1 dong PAYMENT_IN = payment_amount (khong phai so tien sao ke)',
  (SELECT count(*) FROM reconciliations r JOIN invoice_payments p ON p.id = r.payment_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.result IN ('MATCHED','OVERPAID') AND p.confirmation_source = 'BANK_MATCH'
       AND (SELECT count(*) FROM account_transactions a WHERE a.ref_type = 'INVOICE' AND a.ref_id = p.invoice_id
              AND a.txn_type = 'PAYMENT_IN' AND a.account_id = p.account_id AND a.signed_amount = p.payment_amount
              AND a.occurred_at = p.confirmed_at) <> 1),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.result IN ('MATCHED','OVERPAID'))
UNION ALL SELECT 'I-M10-c2 moi khoan BANK_MATCH thuoc ket qua MATCHED/OVERPAID hoac UNDERPAID da COLLECT_REMAINDER',
  (SELECT count(*) FROM invoice_payments p WHERE p.store_id IN (SELECT id FROM st) AND p.confirmation_source = 'BANK_MATCH'
     AND NOT EXISTS (SELECT 1 FROM reconciliations r WHERE r.payment_id = p.id AND (r.result IN ('MATCHED','OVERPAID')
       OR (r.result = 'UNDERPAID' AND r.resolution_action = 'COLLECT_REMAINDER')))),
  (SELECT count(*) FROM invoice_payments p WHERE p.store_id IN (SELECT id FROM st) AND p.confirmation_source = 'BANK_MATCH')
UNION ALL SELECT 'I-M10-d counterparty_account khong co chuoi >= 5 chu so lien nhau',
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.counterparty_account ~ '[0-9]{5,}'),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.counterparty_account IS NOT NULL)
UNION ALL SELECT 'I-M10-9 STATEMENT_IMPORT <=> import_batch_id; lan nhap cung cua hang va tai khoan',
  (SELECT count(*) FROM bank_transactions t LEFT JOIN bank_statement_imports i ON i.id = t.import_batch_id
     WHERE t.store_id IN (SELECT id FROM st)
       AND ((t.data_source = 'STATEMENT_IMPORT') <> (t.import_batch_id IS NOT NULL)
            OR (t.import_batch_id IS NOT NULL AND (i.store_id <> t.store_id OR i.account_id <> t.account_id)))),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-e actual_amount cua ket qua = so tien giao dich ngan hang',
  (SELECT count(*) FROM reconciliations r JOIN bank_transactions t ON t.id = r.bank_transaction_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.actual_amount <> t.amount),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-f ket qua cua cua hang nao thi giao dich cua cua hang do',
  (SELECT count(*) FROM reconciliations r JOIN bank_transactions t ON t.id = r.bank_transaction_id
     WHERE r.store_id IN (SELECT id FROM st) AND t.store_id <> r.store_id),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-g tai khoan nhan khoan BANK_MATCH la tai khoan cua sao ke (khong ACCOUNT_MISMATCH)',
  (SELECT count(*) FROM reconciliations r JOIN invoice_payments p ON p.id = r.payment_id
     JOIN bank_transactions t ON t.id = r.bank_transaction_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED')
       AND p.account_id <> t.account_id),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st)
     AND r.result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED'))
UNION ALL SELECT 'I-05a so du TK = tong so cai (gom OPENING) cho tai khoan BANK',
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st) AND a.account_type = 'BANK'
     AND a.current_balance <> COALESCE((SELECT sum(signed_amount) FROM account_transactions t WHERE t.account_id = a.id), 0)),
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st) AND a.account_type = 'BANK')
UNION ALL SELECT 'I-M10-h lan nhap luu statement_end_balance (Q-M10-27) va khong luu noi dung',
  (SELECT count(*) FROM bank_statement_imports i WHERE i.store_id IN (SELECT id FROM st)
     AND (NOT (i.result_summary ? 'statement_end_balance') OR NOT (i.result_summary ? 'statement_end_time')
          OR i.result_summary::text ~* '(description|counterparty)')),
  (SELECT count(*) FROM bank_statement_imports i WHERE i.store_id IN (SELECT id FROM st))
-- Vong B2a (resolve): ba cot processed_* / resolution_* di cung nhau va khop trang thai xu ly
UNION ALL SELECT 'I-M10-i xu ly: UNHANDLED <=> chua co processed_at; IGNORED <=> IGNORE; RESOLVED co hanh dong khac IGNORE hoac sinh ra RESOLVED (MATCHED, MANUAL_CONFIRMED)',
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND NOT (
     (r.processing_status = 'UNHANDLED' AND r.processed_at IS NULL AND r.resolution_action IS NULL)
     OR (r.processing_status = 'IGNORED' AND r.resolution_action = 'IGNORE' AND r.processed_by IS NOT NULL)
     OR (r.processing_status = 'RESOLVED' AND r.resolution_action IS NULL AND r.result IN ('MATCHED','MANUAL_CONFIRMED'))
     OR (r.processing_status = 'RESOLVED' AND r.resolution_action IN ('MATCH_TO_PAYMENT','REFUND_CUSTOMER',
           'RECORD_OTHER_INCOME','COLLECT_REMAINDER') AND r.processed_by IS NOT NULL))),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'I-M10-j hanh dong khop voi ket qua: MATCH_TO_PAYMENT => MATCHED; COLLECT_REMAINDER => UNDERPAID; REFUND_CUSTOMER chi UNMATCHED/OVERPAID; RECORD_OTHER_INCOME chi UNMATCHED/OVERPAID',
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.resolution_action IS NOT NULL AND NOT (
     (r.resolution_action = 'MATCH_TO_PAYMENT' AND r.result = 'MATCHED')
     OR (r.resolution_action = 'COLLECT_REMAINDER' AND r.result = 'UNDERPAID')
     OR (r.resolution_action IN ('REFUND_CUSTOMER','RECORD_OTHER_INCOME') AND r.result IN ('UNMATCHED','OVERPAID'))
     OR r.resolution_action = 'IGNORE')),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.resolution_action IS NOT NULL)
UNION ALL SELECT 'I-M10-k COLLECT_REMAINDER: khoan cua ket qua la BANK_TRANSFER da xac nhan BANK_MATCH dung bang so da nhan',
  (SELECT count(*) FROM reconciliations r LEFT JOIN invoice_payments p ON p.id = r.payment_id
     WHERE r.store_id IN (SELECT id FROM st) AND r.resolution_action = 'COLLECT_REMAINDER'
       AND NOT (p.payment_method = 'BANK_TRANSFER' AND p.status = 'CONFIRMED' AND p.confirmation_source = 'BANK_MATCH'
                AND p.payment_amount = r.actual_amount)),
  (SELECT count(*) FROM reconciliations r WHERE r.store_id IN (SELECT id FROM st) AND r.resolution_action = 'COLLECT_REMAINDER')
-- Vong B2b (nhap tay, 5.9): giao dich MANUAL khong co so du sau giao dich, khong thuoc lan nhap nao, provider = MANUAL
UNION ALL SELECT 'I-M10-l giao dich MANUAL: provider MANUAL, khong balance_after_txn, khong import_batch_id',
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.data_source = 'MANUAL'
     AND (t.provider <> 'MANUAL' OR t.balance_after_txn IS NOT NULL OR t.import_batch_id IS NOT NULL)),
  (SELECT count(*) FROM bank_transactions t WHERE t.store_id IN (SELECT id FROM st) AND t.data_source = 'MANUAL')
UNION ALL SELECT 'I-05b so du moi tai khoan (moi loai) = tong so cai',
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st)
     AND a.current_balance <> COALESCE((SELECT sum(signed_amount) FROM account_transactions t WHERE t.account_id = a.id), 0)),
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st));
