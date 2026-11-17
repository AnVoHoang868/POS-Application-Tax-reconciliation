"""M11 Tính thuế hộ kinh doanh (ADR-M11-0001). Lát S2: bảng luật, `rules`, router `/tax`; engine thuần ở `engine`."""
from app.modules.tax.api.controller import router as tax_router
from app.modules.tax.api.einvoice_controller import router as _einvoice_router

tax_router.include_router(_einvoice_router)  # /tax/einvoices/... (S6), kept out of controller.py

__all__ = ["tax_router"]
