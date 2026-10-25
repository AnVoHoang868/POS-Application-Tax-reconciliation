from pydantic_settings import BaseSettings, SettingsConfigDict
from typing import Optional


class Settings(BaseSettings):
    PROJECT_NAME: str = "PosTax - Hybrid Mobile POS & Tax Compliance System"
    ENVIRONMENT: str = "development"
    API_V1_STR: str = "/api/v1"

    # PostgreSQL Database URL
    DATABASE_URL: str = "postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db"

    # JWT & Auth Settings
    JWT_SECRET_KEY: str = "pos-tax-super-secret-key-change-in-production-min-32-chars-long"
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24  # 24 hours for daily cashier/staff shift

    # SePay Webhook Settings
    SEPAY_API_KEY: Optional[str] = "test_sepay_api_key"
    SEPAY_WEBHOOK_TOKEN: Optional[str] = "test_sepay_token"

    # Dynamic VietQR Settings
    VIETQR_BANK_CODE: str = "MB"
    VIETQR_ACCOUNT_NUMBER: str = "0987654321"
    VIETQR_ACCOUNT_NAME: str = "HO KINH DOANH AN VO"
    VIETQR_TEMPLATE: str = "compact2"

    # Product images (M2-R10 [NHÁP])
    MEDIA_DIR: str = "media"
    MEDIA_URL: str = "/media"
    PRODUCT_IMAGE_MAX_COUNT: int = 5
    PRODUCT_IMAGE_MAX_BYTES: int = 2 * 1024 * 1024      # after compression
    PRODUCT_IMAGE_MAX_UPLOAD_BYTES: int = 10 * 1024 * 1024  # raw upload

    # POS (M5): quét hủy hóa đơn chờ thanh toán quá hạn, và chặn ghi khi gói hết hạn (bật khi M12 xong)
    POS_EXPIRY_SWEEP_ENABLED: bool = True
    POS_EXPIRY_SWEEP_SECONDS: int = 60
    ENFORCE_SUBSCRIPTION_READ_ONLY: bool = False

    # Tax Threshold (Decree 141/2026/ND-CP) - 1 Billion VND
    TAX_ANNUAL_THRESHOLD: int = 1_000_000_000

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )


settings = Settings()
