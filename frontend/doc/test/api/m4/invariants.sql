-- Bat bien M4 tren cac cua hang QA (ten bat dau 'qa-test-m4'). Moi dong: ten | so vi pham (0 = dat) | tong so doi tuong kiem
-- Chay: docker exec -i postax-local-postgres psql -U postax_user -d postax_db < invariants.sql
WITH st AS (SELECT id FROM stores WHERE name LIKE 'qa-test-m4%'),
exp AS (
  SELECT c.id, c.loyalty_points,
    COALESCE((SELECT sum(i.loyalty_points_earned) FROM invoices i WHERE i.customer_id=c.id AND i.status='COMPLETED'),0)
  - COALESCE((SELECT sum(i.loyalty_points_redeemed) FROM invoices i WHERE i.customer_id=c.id AND i.status IN ('PENDING_PAYMENT','COMPLETED')),0) AS expected
  FROM customers c WHERE c.store_id IN (SELECT id FROM st))
SELECT 'INV-1a diem khach = sum(earned) - sum(redeemed)' AS inv, (SELECT count(*) FROM exp WHERE loyalty_points <> expected) AS violations, (SELECT count(*) FROM exp) AS checked
UNION ALL SELECT 'INV-1b diem khach >= 0', (SELECT count(*) FROM customers WHERE store_id IN (SELECT id FROM st) AND loyalty_points < 0), (SELECT count(*) FROM customers WHERE store_id IN (SELECT id FROM st))
UNION ALL SELECT 'INV-2 used_count = so hoa don khong huy gan voucher',
  (SELECT count(*) FROM vouchers v WHERE v.store_id IN (SELECT id FROM st) AND v.used_count <> (SELECT count(*) FROM invoices i WHERE i.voucher_id=v.id AND i.status <> 'CANCELLED')),
  (SELECT count(*) FROM vouchers v WHERE v.store_id IN (SELECT id FROM st))
UNION ALL SELECT 'INV-3 used_count <= usage_limit',
  (SELECT count(*) FROM vouchers v WHERE v.store_id IN (SELECT id FROM st) AND v.usage_limit IS NOT NULL AND v.used_count > v.usage_limit),
  (SELECT count(*) FROM vouchers v WHERE v.store_id IN (SELECT id FROM st) AND v.usage_limit IS NOT NULL)
UNION ALL SELECT 'INV-4a SDT khach chua xoa trung trong cua hang',
  (SELECT count(*) FROM (SELECT store_id, phone FROM customers WHERE is_deleted=false AND phone IS NOT NULL AND store_id IN (SELECT id FROM st) GROUP BY 1,2 HAVING count(*)>1) x),
  (SELECT count(*) FROM customers WHERE is_deleted=false AND phone IS NOT NULL AND store_id IN (SELECT id FROM st))
UNION ALL SELECT 'INV-4b ma voucher trung khong phan biet hoa thuong',
  (SELECT count(*) FROM (SELECT store_id, upper(code) FROM vouchers WHERE store_id IN (SELECT id FROM st) GROUP BY 1,2 HAVING count(*)>1) x),
  (SELECT count(*) FROM vouchers WHERE store_id IN (SELECT id FROM st))
UNION ALL SELECT 'INV-5 ma voucher luu HOA',
  (SELECT count(*) FROM vouchers WHERE store_id IN (SELECT id FROM st) AND code <> upper(code)),
  (SELECT count(*) FROM vouchers WHERE store_id IN (SELECT id FROM st))
UNION ALL SELECT 'INV-6 hoa don giu lien ket khach da xoa mem (khong mo coi)',
  (SELECT count(*) FROM invoices i WHERE i.store_id IN (SELECT id FROM st) AND i.customer_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM customers c WHERE c.id=i.customer_id)),
  (SELECT count(*) FROM invoices i WHERE i.store_id IN (SELECT id FROM st) AND i.customer_id IS NOT NULL)
UNION ALL SELECT 'INV-7 khach/voucher cung cua hang voi hoa don',
  (SELECT count(*) FROM invoices i WHERE i.store_id IN (SELECT id FROM st) AND ((i.customer_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM customers c WHERE c.id=i.customer_id AND c.store_id=i.store_id)) OR (i.voucher_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM vouchers v WHERE v.id=i.voucher_id AND v.store_id=i.store_id)))),
  (SELECT count(*) FROM invoices i WHERE i.store_id IN (SELECT id FROM st));
