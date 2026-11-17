"""einvoice-mock app factory. MÔ PHỎNG: not a real provider, codes carry the MOCK- prefix."""
from __future__ import annotations

from typing import Optional

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from .body_limit import BodyLimitMiddleware
from .config import MAX_BODY_BYTES, load_settings
from .db import Database
from .errors import MockError
from .models import RequestLog
from .provider.router import health_router, router
from .runtime import Runtime


def create_app(runtime: Optional[Runtime] = None) -> FastAPI:
    if runtime is None:
        settings = load_settings()
        runtime = Runtime(db=Database(settings.db_path), api_key=settings.api_key)
    app = FastAPI(title="einvoice-mock (MÔ PHỎNG)", version="1.0.0",
                  description="Giả lập nhà cung cấp hóa đơn điện tử và hệ thống cấp mã của cơ quan thuế.")
    app.state.runtime = runtime

    @app.exception_handler(MockError)
    async def mock_error(_: Request, err: MockError) -> JSONResponse:
        return JSONResponse(err.body, status_code=err.status_code)

    @app.exception_handler(RequestValidationError)
    async def validation_error(_: Request, err: RequestValidationError) -> JSONResponse:
        return JSONResponse({"code": "INVALID_QUERY", "message": "Tham số không hợp lệ"}, status_code=422)

    @app.middleware("http")
    async def request_log(request: Request, call_next):
        response = await call_next(request)
        if request.url.path != "/v1/health" and runtime.db._ready:
            async with runtime.db.session_factory() as session:
                session.add(RequestLog(at=runtime.now_iso(), method=request.method, path=request.url.path[:200],
                                       status_code=response.status_code))
                await session.commit()
        return response

    app.add_middleware(BodyLimitMiddleware, max_bytes=MAX_BODY_BYTES)
    app.include_router(health_router)
    app.include_router(router)
    return app


app = create_app()
