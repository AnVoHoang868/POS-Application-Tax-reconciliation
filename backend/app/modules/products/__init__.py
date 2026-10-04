from app.modules.products.controller import (
    router as products_router,
    categories_router,
    sync_router,
)

__all__ = ["products_router", "categories_router", "sync_router"]
