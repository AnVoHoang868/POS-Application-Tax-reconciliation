import asyncio, json, statistics, sys, time
import asyncpg

DSN = "postgresql://bench:bench_pw_local@localhost:55440/bench"
RUNS = 7


def scan_kinds(plan, acc):
    t = plan.get("Node Type", "")
    if "Scan" in t:
        acc.append(t.replace(" Scan", "") + (":" + plan["Index Name"] if "Index Name" in plan else ""))
    for c in plan.get("Plans", []):
        scan_kinds(c, acc)
    return acc


async def main():
    c = await asyncpg.connect(DSN)
    store = await c.fetchval("select id from stores order by created_at offset 24 limit 1")
    acct = await c.fetchval("select id from accounts where store_id=$1", store)
    prod = await c.fetchval("select id from products where store_id=$1 limit 1", store)
    inv = await c.fetchrow("select id, invoice_code from invoices where store_id=$1 order by completed_at desc offset 500 limit 1", store)
    n_inv = await c.fetchval("select count(*) from invoices")

    Q = [
        ("Danh sách 50 hóa đơn mới nhất của 1 cửa hàng",
         "select id,invoice_code,completed_at,payment_amount from invoices where store_id=$1 and status='COMPLETED' order by completed_at desc limit 50", [store]),
        ("Chi tiết 1 hóa đơn (đầu phiếu + dòng hàng)",
         "select i.*, d.* from invoices i join invoice_details d on d.invoice_id=i.id where i.id=$1", [inv["id"]]),
        ("Tra hóa đơn theo mã (không phân biệt hoa thường)",
         "select id from invoices where store_id=$1 and lower(invoice_code)=lower($2)", [store, inv["invoice_code"]]),
        ("Doanh thu 1 quý của 1 cửa hàng (bán trừ trả)",
         """select
              (select coalesce(sum(d.amount),0) from invoice_details d join invoices i on i.id=d.invoice_id
                where i.store_id=$1 and i.status='COMPLETED' and d.line_type in ('NORMAL','COMBO_CHILD')
                  and i.completed_at >= '2026-04-01+07' and i.completed_at < '2026-07-01+07')
            - (select coalesce(sum(rd.amount),0) from return_order_details rd join return_orders r on r.id=rd.return_order_id
                where r.store_id=$1 and r.status='COMPLETED' and rd.line_type<>'COMBO_PARENT'
                  and r.return_time >= '2026-04-01+07' and r.return_time < '2026-07-01+07')""", [store]),
        ("Doanh thu cả năm theo tháng của 1 cửa hàng (dashboard)",
         "select date_trunc('month', completed_at at time zone 'Asia/Ho_Chi_Minh') m, sum(payment_amount) from invoices where store_id=$1 and status='COMPLETED' group by 1 order by 1", [store]),
        ("Sổ quỹ: 50 giao dịch gần nhất của 1 tài khoản",
         "select id,txn_type,signed_amount,balance_after,occurred_at from account_transactions where account_id=$1 order by occurred_at desc limit 50", [acct]),
        ("Đối chiếu số dư quỹ = tổng sổ cái (1 tài khoản)",
         "select coalesce(sum(signed_amount),0) from account_transactions where account_id=$1", [acct]),
        ("Sổ kho: 50 dòng gần nhất của 1 sản phẩm",
         "select id,movement_type,quantity,occurred_at from stock_movements where product_id=$1 order by seq desc limit 50", [prod]),
        ("Top 10 sản phẩm bán chạy năm nay của 1 cửa hàng",
         """select d.product_id, sum(d.quantity) q from invoice_details d join invoices i on i.id=d.invoice_id
            where i.store_id=$1 and i.status='COMPLETED' group by 1 order by q desc limit 10""", [store]),
        ("[Đối chứng] Tổng doanh thu TOÀN HỆ THỐNG (quét mọi cửa hàng)",
         "select sum(payment_amount) from invoices where status='COMPLETED'", []),
    ]
    rows = []
    for name, sql, args in Q:
        times, kinds = [], []
        for r in range(RUNS):
            plan = (await c.fetchval("explain (analyze, format json) " + sql, *args))
            plan = json.loads(plan)[0]
            times.append(plan["Execution Time"])
            if r == 0:
                kinds = scan_kinds(plan["Plan"], [])
        rows.append((name, statistics.median(times), min(times), max(times), sorted(set(kinds))))
    print(f"invoices={n_inv}")
    for name, med, mn, mx, k in rows:
        print(f"{med:9.2f} ms (min {mn:.2f}, max {mx:.2f}) | {name} | {', '.join(k)}")

    # write latency: one full invoice (header + 3 lines + payment + ledger row) per transaction
    ts = []
    pr = await c.fetch("select id, selling_price from products where store_id=$1 limit 3", store)
    uid = await c.fetchval("select id from users where store_id=$1", store)
    for i in range(300):
        t0 = time.perf_counter()
        async with c.transaction():
            iid = await c.fetchval("select u7(now())")
            tot = sum(p["selling_price"] for p in pr)
            await c.execute(
                "insert into invoices(id,store_id,invoice_code,created_by,created_time,completed_at,total_amount,voucher_discount_amount,manual_discount_amount,loyalty_discount_amount,discount_amount,payment_amount,paid_amount,status,return_status,request_hash) "
                "values($1,$2,$3,$4,now(),now(),$5,0,0,0,0,$5,$5,'COMPLETED','NONE',repeat('a',64))", iid, store, f"BENCH{i:06d}", uid, tot)
            for ln, p in enumerate(pr, 1):
                await c.execute(
                    "insert into invoice_details(id,invoice_id,line_no,line_type,product_id,quantity,list_price,selling_price,cost_price,discount_amount,amount,tax_category_code,vat_rate_snapshot,pit_rate_snapshot,warranty_days,returned_quantity) "
                    "values(u7(now()),$1,$2,'NORMAL',$3,1,$4,$4,0,0,$4,'DISTRIBUTION_GOODS',0.01,0.005,0,0)", iid, ln, p["id"], p["selling_price"])
                await c.execute(
                    "insert into stock_movements(id,store_id,product_id,movement_type,quantity,balance_after,unit_cost,ref_type,ref_id,occurred_at) values(u7(now()),$1,$2,'SALE_OUT',-1,0,0,'INVOICE',$3,now())",
                    store, p["id"], iid)
            await c.execute(
                "insert into invoice_payments(id,store_id,invoice_id,account_id,payment_method,payment_amount,status,confirmation_source,confirmed_at,payment_fee,created_at) values(u7(now()),$1,$2,$3,'CASH',$4,'CONFIRMED','INSTANT',now(),0,now())",
                store, iid, acct, tot)
            await c.execute(
                "insert into account_transactions(id,store_id,account_id,txn_type,signed_amount,balance_after,ref_type,ref_id,occurred_at) values(u7(now()),$1,$2,'PAYMENT_IN',$3,0,'INVOICE',$4,now())",
                store, acct, tot, iid)
        ts.append((time.perf_counter() - t0) * 1000)
    ts.sort()
    print(f"Ghi 1 hóa đơn trọn vẹn (1+3+3+1+1 dòng, 1 giao dịch): median {statistics.median(ts):.2f} ms, p95 {ts[int(len(ts)*.95)]:.2f} ms, 300 lần")
    # clean up bench rows so repeated runs stay comparable
    await c.execute("delete from account_transactions where ref_id in (select id from invoices where invoice_code like 'BENCH%')")
    await c.execute("delete from stock_movements where ref_id in (select id from invoices where invoice_code like 'BENCH%')")
    await c.execute("delete from invoice_payments where invoice_id in (select id from invoices where invoice_code like 'BENCH%')")
    await c.execute("delete from invoice_details where invoice_id in (select id from invoices where invoice_code like 'BENCH%')")
    await c.execute("delete from invoices where invoice_code like 'BENCH%'")
    await c.close()

asyncio.run(main())
