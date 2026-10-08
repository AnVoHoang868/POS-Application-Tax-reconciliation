from fastapi import APIRouter
from app.core.config import settings
from app.core.responses import ApiResponse, ok

router = APIRouter(tags=["System & Health"])


@router.get("/health", response_model=ApiResponse[dict])
async def health_check():
    return ok({
        "status": "healthy",
        "service": settings.PROJECT_NAME,
        "environment": settings.ENVIRONMENT,
    })


@router.get("/", response_model=ApiResponse[dict])
async def root():
    return ok(
        {
            "docs": "/docs",
            "health": "/health",
            "api_v1": settings.API_V1_STR,
        },
        message="Welcome to PosTax Backend API",
    )
