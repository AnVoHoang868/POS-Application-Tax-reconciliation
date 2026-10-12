from fastapi import APIRouter
from app.core.config import settings

router = APIRouter(tags=["System & Health"])


@router.get("/health")
async def health_check():
    return {
        "status": "healthy",
        "service": settings.PROJECT_NAME,
        "environment": settings.ENVIRONMENT,
    }


@router.get("/")
async def root():
    return {
        "message": "Welcome to PosTax Backend API",
        "docs": "/docs",
        "health": "/health",
        "api_v1": settings.API_V1_STR,
    }
