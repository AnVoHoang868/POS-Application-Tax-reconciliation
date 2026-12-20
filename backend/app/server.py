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
from app.modules.reconciliation import bank_transactions_router, reconciliation_router
from app.modules.tax import tax_router
from app.modules.bank_webhooks import WEBHOOKS_PREFIX, webhook_settings_router, webhooks_router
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
from app.modules.reports import reports_router
from app.modules.pos.expiry import run_expiry_loop
from app.modules.ai import ai_router
from app.modules.notifications import devices_router, notifications_router
from app.modules.notifications.fcm import get_fcm_client
from app.modules.notifications.worker import run_push_loop
from app.modules.tax.einvoice.factory import get_provider
from app.modules.tax.alerts import run_tax_alert_loop
from app.modules.tax.einvoice.worker import run_einvoice_loop


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup: schema is managed by Alembic only (BR-SEC-04); seed reference data.
    async with AsyncSessionLocal() as session:
        await seed_tax_categories(session)

    # M5 background task: cancel pending-payment invoices past their timeout
    expiry_task = None
    if settings.POS_EXPIRY_SWEEP_ENABLED:
        expiry_task = asyncio.create_task(run_expiry_loop(AsyncSessionLocal, settings.POS_EXPIRY_SWEEP_SECONDS))

    # M11 background task: scan, send and sync e-invoices. The provider is built whenever EINVOICE_PROVIDER is not NONE,
    # even with the worker off, so a bad configuration (e.g. dev key in production, BR-SEC-04) stops the start-up.
    einvoice_task = None
    einvoice_provider = get_provider()
    if einvoice_provider is not None and settings.EINVOICE_WORKER_ENABLED:
        einvoice_task = asyncio.create_task(run_einvoice_loop(
            AsyncSessionLocal, einvoice_provider, settings.EINVOICE_WORKER_SECONDS, settings.EINVOICE_BATCH_SIZE))

    # Push notifications (FCM): only when the service-account file is configured; otherwise notifications stay in-app.
    push_task = None
    if get_fcm_client() is not None:
        push_task = asyncio.create_task(run_push_loop(AsyncSessionLocal, settings.FCM_PUSH_INTERVAL_SECONDS))

    tax_alert_task = None
    if settings.TAX_ALERT_ENABLED:
        tax_alert_task = asyncio.create_task(run_tax_alert_loop(AsyncSessionLocal, settings.TAX_ALERT_SECONDS))

    yield

    # Shutdown
    for task in (expiry_task, einvoice_task, push_task, tax_alert_task):
        if task is not None:
            task.cancel()
            await asyncio.gather(task, return_exceptions=True)
    if einvoice_provider is not None:
        await einvoice_provider.aclose()  # release the shared httpx client
    await engine.dispose()


def create_app() -> FastAPI:
    app = FastAPI(
        title=settings.PROJECT_NAME,
        description="Backend POS Di động, Đối soát dòng tiền ngân hàng SePay và Tự động hóa Kê khai Thuế 01/CNKD (bộ luật thuế hộ kinh doanh HKD_2026_V1)",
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

    @app.middleware("http")
    async def security_headers_middleware(request: Request, call_next):
        """Baseline hardening headers. HSTS is sent by Nginx (it is the one terminating HTTPS), not here.
        API responses carry business data (revenue, tax, customers), so they must not be cached by browsers or proxies."""
        response = await call_next(request)
        response.headers.setdefault("X-Content-Type-Options", "nosniff")
        response.headers.setdefault("Referrer-Policy", "no-referrer")
        response.headers.setdefault("X-Frame-Options", "DENY")
        if request.url.path.startswith(api_prefix):
            response.headers.setdefault("Cache-Control", "no-store")
        return response

    # Middlewares
    app.add_middleware(
        CORSMiddleware,
        # Bearer token đi trong header, không dùng cookie: không cần credentials. Danh sách origin lấy từ cấu hình.
        allow_origins=settings.CORS_ORIGINS,
        allow_credentials=False,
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
    app.include_router(reports_router, prefix=settings.API_V1_STR)
    app.include_router(ai_router, prefix=settings.API_V1_STR)
    app.include_router(notifications_router, prefix=settings.API_V1_STR)
    app.include_router(devices_router, prefix=settings.API_V1_STR)

    return app


app = create_app()
