-- Benchmark data generator (throwaway DB only). psql -v stores=50 -v per_store=2000
\set ON_ERROR_STOP on
\timing on

CREATE OR REPLACE FUNCTION public.u7(ts timestamptz) RETURNS uuid AS $$
  SELECT (lpad(to_hex((extract(epoch from ts)*1000)::bigint),12,'0') || '7' || substr(md5(random()::text||clock_timestamp()::text),1,3)
          || '8' || substr(md5(random()::text||clock_timestamp()::text),1,15))::uuid
$$ LANGUAGE sql VOLATILE;

INSERT INTO tax_categories(id,name,vat_rate,pit_rate,rule_version,industry_code)
VALUES ('DISTRIBUTION_GOODS','Phan phoi hang hoa',0.0100,0.0050,'HKD_2026_V1','DISTRIBUTION')
ON CONFLICT DO NOTHING;

-- stores
CREATE TEMP TABLE t_store AS
SELECT g AS n, u7('2026-01-01'::timestamptz + g * interval '1 second') AS id FROM generate_series(1,:stores) g;
INSERT INTO stores(id,name,status,webhook_key)
SELECT id,'Cua hang '||n,'ACTIVE','whk_'||n||'_'||md5(id::text) FROM t_store;

INSERT INTO users(id,store_id,full_name,username,email,hashed_password,role,status)
SELECT u7('2026-01-01'::timestamptz + n*interval '1 second'), id,'Chu '||n,'admin','owner'||n||'@bench.test','x','ADMIN','ACTIVE' FROM t_store;
CREATE TEMP TABLE t_user AS SELECT store_id, id FROM users;

CREATE TEMP TABLE t_acc AS
SELECT s.id AS store_id, u7('2026-01-01'::timestamptz + s.n*interval '1 second') AS id FROM t_store s;
INSERT INTO accounts(id,store_id,name,account_type,opening_balance,current_balance,currency,is_default,status)
SELECT id,store_id,'Quy tien mat','CASH',0,0,'VND',true,'ACTIVE' FROM t_acc;

-- products: 200 / store
CREATE TEMP TABLE t_prod AS
SELECT s.id AS store_id, p AS n, u7('2026-01-02'::timestamptz + (s.n*1000+p)*interval '1 second') AS id,
       (20000 + (random()*480000)::int/1000*1000) AS price
FROM t_store s, generate_series(1,200) p;
INSERT INTO products(id,store_id,sku,name,selling_price,purchase_price,average_cost,stock_quantity,min_stock_alert,
                     track_warranty,warranty_days,track_expiry,business_status,tax_category_code,is_deleted,is_inventory_tracked,product_type,vat_reduction_status)
SELECT id,store_id,'SKU'||n,'San pham '||n,price,(price*0.7)::int,(price*0.7)::int,1000,5,false,0,false,'ON_SALE','DISTRIBUTION_GOODS',false,true,'GOODS','UNREVIEWED' FROM t_prod;

-- customers: 300 / store
INSERT INTO customers(id,store_id,name,phone,status,is_deleted)
SELECT u7('2026-01-03'::timestamptz + (s.n*1000+c)*interval '1 second'), s.id,'Khach '||c,'09'||lpad((s.n*1000+c)::text,8,'0'),'ACTIVE',false
FROM t_store s, generate_series(1,300) c;

-- invoices skeleton
CREATE TEMP TABLE t_inv AS
SELECT s.id AS store_id, i AS n,
       ts AS ts,
       u7(ts) AS id,
       (SELECT id FROM t_user u WHERE u.store_id=s.id) AS created_by,
       (SELECT id FROM t_acc a WHERE a.store_id=s.id) AS account_id
FROM t_store s, generate_series(1,:per_store) i,
     LATERAL (SELECT '2026-01-01'::timestamptz + (i::numeric/:per_store) * interval '350 days' + random()*interval '6 hours' AS ts) x;
CREATE INDEX ON t_inv(id);

-- details: 3 lines / invoice
CREATE TEMP TABLE t_det AS
SELECT i.id AS invoice_id, i.store_id, l AS line_no,
       p.id AS product_id, p.price AS price, (1+(random()*3)::int) AS qty
FROM t_inv i, generate_series(1,3) l
JOIN LATERAL (SELECT id, price FROM t_prod pp WHERE pp.store_id=i.store_id AND pp.n = 1+((i.n*7 + l*13) % 200) LIMIT 1) p ON true;
CREATE INDEX ON t_det(invoice_id);

INSERT INTO invoices(id,store_id,invoice_code,created_by,customer_id,created_time,completed_at,total_amount,voucher_discount_amount,
                     manual_discount_amount,loyalty_discount_amount,discount_amount,payment_amount,paid_amount,status,return_status,request_hash)
SELECT i.id,i.store_id,'HD'||lpad(i.n::text,6,'0'),i.created_by,NULL,i.ts,i.ts,d.tot,0,0,0,0,d.tot,d.tot,'COMPLETED','NONE',md5(i.id::text)||md5(i.id::text)
FROM t_inv i JOIN (SELECT invoice_id, sum(price*qty) AS tot FROM t_det GROUP BY invoice_id) d ON d.invoice_id=i.id;

INSERT INTO invoice_details(id,invoice_id,line_no,line_type,product_id,quantity,list_price,selling_price,cost_price,discount_amount,amount,
                            tax_category_code,vat_rate_snapshot,pit_rate_snapshot,warranty_days,returned_quantity)
SELECT u7(i.ts + d.line_no*interval '1 millisecond'), d.invoice_id, d.line_no,'NORMAL',d.product_id,d.qty,d.price,d.price,(d.price*0.7)::int,0,d.price*d.qty,
       'DISTRIBUTION_GOODS',0.0100,0.0050,0,0
FROM t_det d JOIN t_inv i ON i.id=d.invoice_id;

INSERT INTO invoice_payments(id,store_id,invoice_id,account_id,payment_method,payment_amount,status,confirmation_source,confirmed_at,payment_fee,created_at)
SELECT u7(i.ts), i.store_id, i.id, i.account_id,'CASH',d.tot,'CONFIRMED','INSTANT',i.ts,0,i.ts
FROM t_inv i JOIN (SELECT invoice_id, sum(price*qty) AS tot FROM t_det GROUP BY invoice_id) d ON d.invoice_id=i.id;

INSERT INTO account_transactions(id,store_id,account_id,txn_type,signed_amount,balance_after,ref_type,ref_id,occurred_at)
SELECT u7(i.ts), i.store_id, i.account_id,'PAYMENT_IN',d.tot,d.tot,'INVOICE',i.id,i.ts
FROM t_inv i JOIN (SELECT invoice_id, sum(price*qty) AS tot FROM t_det GROUP BY invoice_id) d ON d.invoice_id=i.id;

INSERT INTO stock_movements(id,store_id,product_id,movement_type,quantity,balance_after,unit_cost,ref_type,ref_id,occurred_at)
SELECT u7(i.ts + d.line_no*interval '1 millisecond'), d.store_id, d.product_id,'SALE_OUT',-d.qty,0,(d.price*0.7)::int,'INVOICE',d.invoice_id,i.ts
FROM t_det d JOIN t_inv i ON i.id=d.invoice_id;

-- returns: ~5% of invoices, first line, qty 1
CREATE TEMP TABLE t_ret AS
SELECT i.id AS invoice_id, i.store_id, i.created_by, i.account_id, i.ts + interval '2 days' AS rts, i.n,
       (SELECT id FROM invoice_details x WHERE x.invoice_id=i.id AND x.line_no=1) AS det_id, d.product_id, d.price
FROM t_inv i JOIN t_det d ON d.invoice_id=i.id AND d.line_no=1 WHERE i.n % 20 = 0;
CREATE TEMP TABLE t_ret2 AS SELECT *, u7(rts) AS rid FROM t_ret;
INSERT INTO return_orders(id,store_id,return_code,invoice_id,created_by,account_id,return_time,total_refund_amount,refund_method,status,request_hash)
SELECT rid,store_id,'TH'||lpad(n::text,6,'0'),invoice_id,created_by,account_id,rts,price,'CASH','COMPLETED',md5(rid::text)||md5(rid::text) FROM t_ret2;
INSERT INTO return_order_details(id,return_order_id,line_no,line_type,invoice_detail_id,product_id,quantity,refund_price,amount,unit_cost,restock)
SELECT u7(rts), rid,1,'NORMAL',det_id,product_id,1,price,price,(price*0.7)::int,true FROM t_ret2;

ANALYZE;
SELECT 'stores' t,count(*) FROM stores UNION ALL SELECT 'products',count(*) FROM products UNION ALL SELECT 'invoices',count(*) FROM invoices
UNION ALL SELECT 'invoice_details',count(*) FROM invoice_details UNION ALL SELECT 'invoice_payments',count(*) FROM invoice_payments
UNION ALL SELECT 'account_transactions',count(*) FROM account_transactions UNION ALL SELECT 'stock_movements',count(*) FROM stock_movements
UNION ALL SELECT 'return_orders',count(*) FROM return_orders;
