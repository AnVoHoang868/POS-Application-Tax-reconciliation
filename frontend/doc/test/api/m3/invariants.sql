-- Kiem tra bat bien M3 tren cac cua hang QA (ten bat dau 'qa-test-m3') va cua hang QA UI (qa-menu-*).
-- Moi dong: ten bat bien | so vi pham (0 = dat) | tong so doi tuong duoc kiem
-- Chay: docker exec -i postax-local-postgres psql -U postax_user -d postax_db < invariants.sql
WITH st AS (SELECT id FROM stores WHERE name LIKE 'qa-test-m3%' OR id IN (SELECT store_id FROM users WHERE email LIKE 'qa-menu-%202610271301@example.com'))
SELECT 'I-01a ton SP = tong so kho' AS inv,
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st)
     AND p.stock_quantity <> COALESCE((SELECT sum(quantity) FROM stock_movements m WHERE m.product_id=p.id),0)) AS violations,
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st)) AS checked
UNION ALL
SELECT 'I-01b balance_after nhat quan theo seq',
  (SELECT count(*) FROM (SELECT m.id, m.balance_after,
        sum(m.quantity) OVER (PARTITION BY m.product_id ORDER BY m.seq) AS running
      FROM stock_movements m WHERE m.store_id IN (SELECT id FROM st)) x WHERE x.balance_after <> x.running),
  (SELECT count(*) FROM stock_movements m WHERE m.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-01c ton SP am',
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st) AND p.stock_quantity < 0),
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-02a tong lo = ton (SP trackExpiry)',
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st) AND p.track_expiry
     AND p.stock_quantity <> COALESCE((SELECT sum(quantity) FROM inventory_batches b WHERE b.product_id=p.id),0)),
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st) AND p.track_expiry)
UNION ALL
SELECT 'I-02b ton lo = tong so kho cua lo',
  (SELECT count(*) FROM inventory_batches b WHERE b.store_id IN (SELECT id FROM st)
     AND b.quantity <> COALESCE((SELECT sum(quantity) FROM stock_movements m WHERE m.batch_id=b.id),0)),
  (SELECT count(*) FROM inventory_batches b WHERE b.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-02c ton lo am',
  (SELECT count(*) FROM inventory_batches b WHERE b.store_id IN (SELECT id FROM st) AND b.quantity < 0),
  (SELECT count(*) FROM inventory_batches b WHERE b.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-04 SERVICE/COMBO khong co so kho, khong ton, khong tracked',
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st) AND p.product_type IN ('SERVICE','COMBO')
     AND (p.is_inventory_tracked OR p.stock_quantity <> 0 OR EXISTS (SELECT 1 FROM stock_movements m WHERE m.product_id=p.id))),
  (SELECT count(*) FROM products p WHERE p.store_id IN (SELECT id FROM st) AND p.product_type IN ('SERVICE','COMBO'))
UNION ALL
SELECT 'I-05a so du TK = tong so cai (gom OPENING)',
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st)
     AND a.current_balance <> COALESCE((SELECT sum(signed_amount) FROM account_transactions t WHERE t.account_id=a.id),0)),
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-05b balance_after nhat quan theo thu tu ghi',
  (SELECT count(*) FROM (SELECT t.id, t.balance_after, sum(t.signed_amount) OVER (PARTITION BY t.account_id ORDER BY t.created_at, t.occurred_at, t.id) AS running
      FROM account_transactions t WHERE t.store_id IN (SELECT id FROM st)) x WHERE x.balance_after <> x.running),
  (SELECT count(*) FROM account_transactions t WHERE t.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-05c so du am khi khong allowNegative',
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st) AND a.current_balance < 0 AND NOT a.allow_negative),
  (SELECT count(*) FROM accounts a WHERE a.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-07a remain = total - paid',
  (SELECT count(*) FROM supplier_debts d WHERE d.store_id IN (SELECT id FROM st) AND d.remain_amount <> d.total_amount - d.paid_amount),
  (SELECT count(*) FROM supplier_debts d WHERE d.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-07b Supplier.currentDebt = tong remain UNPAID/PARTIAL',
  (SELECT count(*) FROM suppliers s WHERE s.store_id IN (SELECT id FROM st)
     AND s.current_debt <> COALESCE((SELECT sum(remain_amount) FROM supplier_debts d WHERE d.supplier_id=s.id AND d.status IN ('UNPAID','PARTIAL')),0)),
  (SELECT count(*) FROM suppliers s WHERE s.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-07c phieu: debt = total - paid, paid <= total, total = tong dong',
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st)
     AND (r.debt_amount <> r.total_amount - r.paid_amount OR r.paid_amount > r.total_amount
          OR r.total_amount <> COALESCE((SELECT sum(amount) FROM import_receipt_details d WHERE d.import_receipt_id=r.id),0))),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-07d phieu COMPLETED: co no -> dung 1 khoan no; khong no -> 0 khoan',
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st) AND r.status='COMPLETED'
     AND ((r.debt_amount > 0 AND (SELECT count(*) FROM supplier_debts d WHERE d.import_receipt_id=r.id) <> 1)
       OR (r.debt_amount = 0 AND EXISTS (SELECT 1 FROM supplier_debts d WHERE d.import_receipt_id=r.id)))),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st) AND r.status='COMPLETED')
UNION ALL
SELECT 'I-07e phieu CANCELLED: khoan no CANCELLED',
  (SELECT count(*) FROM import_receipts r JOIN supplier_debts d ON d.import_receipt_id=r.id WHERE r.store_id IN (SELECT id FROM st) AND r.status='CANCELLED' AND d.status<>'CANCELLED'),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st) AND r.status='CANCELLED')
UNION ALL
SELECT 'DOI CHIEU so cai: paid = -IMPORT_PAYMENT; REFUND chi o phieu CANCELLED',
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st)
     AND ( COALESCE((SELECT sum(-signed_amount) FROM account_transactions t WHERE t.ref_id=r.id AND t.txn_type='IMPORT_PAYMENT'),0) <> r.paid_amount
        OR COALESCE((SELECT sum(signed_amount) FROM account_transactions t WHERE t.ref_id=r.id AND t.txn_type='IMPORT_CANCEL_REFUND'),0) <> CASE WHEN r.status='CANCELLED' THEN r.paid_amount ELSE 0 END)),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'DOI CHIEU so kho: IMPORT_IN = tong dong phieu; CANCEL_OUT chi o phieu CANCELLED',
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st)
     AND ( COALESCE((SELECT sum(quantity) FROM stock_movements m WHERE m.ref_id=r.id AND m.movement_type='IMPORT_IN'),0) <> COALESCE((SELECT sum(quantity) FROM import_receipt_details d WHERE d.import_receipt_id=r.id),0)
        OR COALESCE((SELECT sum(-quantity) FROM stock_movements m WHERE m.ref_id=r.id AND m.movement_type='IMPORT_CANCEL_OUT'),0) <> CASE WHEN r.status='CANCELLED' THEN COALESCE((SELECT sum(quantity) FROM import_receipt_details d WHERE d.import_receipt_id=r.id),0) ELSE 0 END)),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'I-13 nhat ky: moi phieu co log CREATE; phieu huy co log CANCEL',
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st)
     AND (NOT EXISTS (SELECT 1 FROM audit_logs a WHERE a.target_id=r.id::text AND a.function_module='IMPORT_RECEIPT' AND a.action_type='CREATE')
       OR (r.status='CANCELLED' AND NOT EXISTS (SELECT 1 FROM audit_logs a WHERE a.target_id=r.id::text AND a.function_module='IMPORT_RECEIPT' AND a.action_type='CANCEL')))),
  (SELECT count(*) FROM import_receipts r WHERE r.store_id IN (SELECT id FROM st))
UNION ALL
SELECT 'Trung receipt_code trong cung cua hang (toan DB)',
  (SELECT count(*) FROM (SELECT store_id, receipt_code FROM import_receipts GROUP BY 1,2 HAVING count(*)>1) x),
  (SELECT count(*) FROM import_receipts);
