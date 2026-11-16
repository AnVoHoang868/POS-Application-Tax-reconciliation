"""M11 Tính thuế hộ kinh doanh (ADR-M11-0001). Lát S2: bảng luật, `rules`, router `/tax`; engine thuần ở `engine`."""
from app.modules.tax.api.controller import router as tax_router

__all__ = ["tax_router"]
