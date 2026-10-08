from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.core.config import settings
from app.core.exceptions import RequestIdMiddleware, register_exception_handlers
from app.db.session import engine, Base, AsyncSessionLocal
from app.db.seeders.tax_categories import seed_tax_categories

# System Controller
from app.controllers.health import router as health_router

# Business Modules
from app.modules.auth import auth_router
from app.modules.products import products_router, categories_router, sync_router
from app.modules.orders import orders_router
from app.modules.webhooks import webhooks_router
from app.modules.reconciliation import reconciliation_router
from app.modules.tax_compliance import tax_router
from app.modules.accounts import accounts_router
from app.modules.users.controller import router as users_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup: Initialize DB schema & seed tax categories
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    async with AsyncSessionLocal() as session:
        await seed_tax_categories(session)

    yield

    # Shutdown
    await engine.dispose()


def create_app() -> FastAPI:
    app = FastAPI(
        title=settings.PROJECT_NAME,
        description="Backend POS Di động, Đối soát dòng tiền ngân hàng SePay và Tự động hóa Kê khai Thuế 01/CNKD (Thông tư 40/2021/TT-BTC, Thông tư 50/2026/TT-BTC & Nghị định 141/2026/NĐ-CP)",
        version="1.0.0",
        lifespan=lifespan,
    )

    # Middlewares
    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
        expose_headers=["X-Request-ID"],
    )
    app.add_middleware(RequestIdMiddleware)

    # Unified error envelope {success, data, message, error, requestId}
    register_exception_handlers(app)

    # Mount System Controllers
    app.include_router(health_router)

    # Mount Business Module Routers under API V1
    app.include_router(auth_router, prefix=settings.API_V1_STR)
    app.include_router(products_router, prefix=settings.API_V1_STR)
    app.include_router(categories_router, prefix=settings.API_V1_STR)
    app.include_router(sync_router, prefix=settings.API_V1_STR)
    app.include_router(orders_router, prefix=settings.API_V1_STR)
    app.include_router(webhooks_router, prefix=settings.API_V1_STR)
    app.include_router(reconciliation_router, prefix=settings.API_V1_STR)
    app.include_router(tax_router, prefix=settings.API_V1_STR)
    app.include_router(accounts_router, prefix=settings.API_V1_STR)
    app.include_router(users_router, prefix=settings.API_V1_STR)

    return app


app = create_app()
