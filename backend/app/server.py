import asyncio
import json
import os
from contextlib import asynccontextmanager
from fastapi import FastAPI, Request
from fastapi.responses import Response
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from app.core.config import settings
from app.core.errors import register_exception_handlers, success_body
from app.core.ids import new_uuid7
from app.db.session import engine, AsyncSessionLocal
from app.db.seeders.tax_categories import seed_tax_categories

# System Controller
from app.controllers.health import router as health_router

# Business Modules
from app.modules.auth import auth_router
from app.modules.products import products_router, categories_router, sync_router
from app.modules.orders import orders_router
from app.modules.reconciliation import bank_transactions_router, reconciliation_router
from app.modules.bank_webhooks import WEBHOOKS_PREFIX, webhook_settings_router, webhooks_router
from app.modules.tax_compliance import tax_router
from app.modules.accounts import accounts_router
from app.modules.users.controller import router as users_router
from app.modules.store import store_router
from app.modules.suppliers import suppliers_router
from app.modules.import_receipts import import_receipts_router
from app.modules.supplier_debts import supplier_debts_router
from app.modules.customers import customers_router
from app.modules.vouchers import vouchers_router
from app.modules.pos import pos_router
from app.modules.returns import returns_router
from app.modules.stock_adjustments import stock_adjustments_router
from app.modules.expenses import cashbook_router, categories_router as expense_categories_router, expenses_router
from app.modules.warranty import warranty_router
from app.modules.pos.expiry import run_expiry_loop
from app.modules.ai import ai_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup: schema is managed by Alembic only (BR-SEC-04); seed reference data.
    async with AsyncSessionLocal() as session:
        await seed_tax_categories(session)

    # Tác vụ nền M5: hủy hóa đơn chờ thanh toán quá hạn
    expiry_task = None
    if settings.POS_EXPIRY_SWEEP_ENABLED:
        expiry_task = asyncio.create_task(run_expiry_loop(AsyncSessionLocal, settings.POS_EXPIRY_SWEEP_SECONDS))

    yield

    # Shutdown
    if expiry_task is not None:
        expiry_task.cancel()
        await asyncio.gather(expiry_task, return_exceptions=True)
    await engine.dispose()


def create_app() -> FastAPI:
    app = FastAPI(
        title=settings.PROJECT_NAME,
        description="Backend POS Di động, Đối soát dòng tiền ngân hàng SePay và Tự động hóa Kê khai Thuế 01/CNKD (Thông tư 40/2021/TT-BTC, Thông tư 50/2026/TT-BTC & Nghị định 141/2026/NĐ-CP)",
        version="1.0.0",
        lifespan=lifespan,
    )

    register_exception_handlers(app)

    api_prefix = settings.API_V1_STR
    # Provider callbacks answer in the provider's own format (SePay: exactly {"success": true})
    unwrapped_prefix = f"{api_prefix}{WEBHOOKS_PREFIX}/"

    @app.middleware("http")
    async def envelope_middleware(request: Request, call_next):
        """Assign request_id and wrap successful JSON responses in the standard envelope."""
        request.state.request_id = str(new_uuid7())
        response = await call_next(request)
        response.headers["X-Request-Id"] = request.state.request_id
        ctype = response.headers.get("content-type", "")
        if (
            request.url.path.startswith(api_prefix)
            and not request.url.path.startswith(unwrapped_prefix)
            and response.status_code < 400
            and response.status_code != 204
            and ctype.startswith("application/json")
        ):
            body = b"".join([chunk async for chunk in response.body_iterator])
            try:
                data = json.loads(body) if body else None
            except ValueError:
                return Response(body, status_code=response.status_code,
                                headers=dict(response.headers), media_type=ctype)
            wrapped = json.dumps(success_body(request, data)).encode()
            headers = {k: v for k, v in response.headers.items() if k.lower() != "content-length"}
            return Response(wrapped, status_code=response.status_code,
                            headers=headers, media_type="application/json")
        return response

    # Middlewares
    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    # Product images (M2-R10); file names are unguessable UUIDv7 values
    os.makedirs(settings.MEDIA_DIR, exist_ok=True)
    app.mount(settings.MEDIA_URL, StaticFiles(directory=settings.MEDIA_DIR), name="media")

    # Mount System Controllers
    app.include_router(health_router)

    # Mount Business Module Routers under API V1
    app.include_router(auth_router, prefix=settings.API_V1_STR)
    app.include_router(products_router, prefix=settings.API_V1_STR)
    app.include_router(categories_router, prefix=settings.API_V1_STR)
    app.include_router(sync_router, prefix=settings.API_V1_STR)
    app.include_router(orders_router, prefix=settings.API_V1_STR)
    app.include_router(reconciliation_router, prefix=settings.API_V1_STR)
    app.include_router(bank_transactions_router, prefix=settings.API_V1_STR)
    app.include_router(webhook_settings_router, prefix=settings.API_V1_STR)
    app.include_router(webhooks_router, prefix=settings.API_V1_STR)
    app.include_router(tax_router, prefix=settings.API_V1_STR)
    app.include_router(accounts_router, prefix=settings.API_V1_STR)
    app.include_router(users_router, prefix=settings.API_V1_STR)
    app.include_router(store_router, prefix=settings.API_V1_STR)
    app.include_router(suppliers_router, prefix=settings.API_V1_STR)
    app.include_router(import_receipts_router, prefix=settings.API_V1_STR)
    app.include_router(supplier_debts_router, prefix=settings.API_V1_STR)
    app.include_router(customers_router, prefix=settings.API_V1_STR)
    app.include_router(vouchers_router, prefix=settings.API_V1_STR)
    app.include_router(pos_router, prefix=settings.API_V1_STR)
    app.include_router(returns_router, prefix=settings.API_V1_STR)
    app.include_router(stock_adjustments_router, prefix=settings.API_V1_STR)
    app.include_router(expense_categories_router, prefix=settings.API_V1_STR)
    app.include_router(expenses_router, prefix=settings.API_V1_STR)
    app.include_router(cashbook_router, prefix=settings.API_V1_STR)
    app.include_router(warranty_router, prefix=settings.API_V1_STR)
    app.include_router(ai_router, prefix=settings.API_V1_STR)

    return app


app = create_app()
