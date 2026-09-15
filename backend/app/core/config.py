from pydantic_settings import BaseSettings, SettingsConfigDict
from typing import Optional


class Settings(BaseSettings):
    PROJECT_NAME: str = "PosTax - Hybrid Mobile POS & Tax Compliance System"
    ENVIRONMENT: str = "development"
    API_V1_STR: str = "/api/v1"

    # PostgreSQL Database URL
    DATABASE_URL: str = "postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db"

    # SePay Webhook Settings
    SEPAY_API_KEY: Optional[str] = "test_sepay_api_key"
    SEPAY_WEBHOOK_TOKEN: Optional[str] = "test_sepay_token"

    # Dynamic VietQR Settings
    VIETQR_BANK_CODE: str = "MB"
    VIETQR_ACCOUNT_NUMBER: str = "0987654321"
    VIETQR_ACCOUNT_NAME: str = "HO KINH DOANH AN VO"
    VIETQR_TEMPLATE: str = "compact2"

    # Tax Threshold (Decree 141/2026/ND-CP) - 1 Billion VND
    TAX_ANNUAL_THRESHOLD: int = 1_000_000_000

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )


settings = Settings()
