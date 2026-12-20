from pydantic import ValidationError, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict
from typing import Optional

from sqlalchemy.engine import make_url

# Development-only values (BR-SEC-04). They are public (they are in the repository): any environment other than
# development/test refuses to start with them, or without a value at all.
DEV_JWT_SECRET_KEY = "pos-tax-super-secret-key-change-in-production-min-32-chars-long"
JWT_SECRET_MIN_LENGTH = 32
RELAXED_ENVIRONMENTS = frozenset({"development", "test"})


def is_relaxed_environment(environment: str) -> bool:
    """True for the environments that may run with development defaults (BR-SEC-04)."""
    return (environment or "").strip().lower() in RELAXED_ENVIRONMENTS


def unsafe_secret_problems(jwt_key: Optional[str]) -> list[str]:
    """Why this secret must not run outside development/test (empty list = fine). Names variables, never values.
    Also used by the pre-production check script, which applies it whatever the environment is."""
    problems = []
    jwt_key = (jwt_key or "").strip()
    if not jwt_key or jwt_key == DEV_JWT_SECRET_KEY:
        problems.append("JWT_SECRET_KEY thiếu hoặc còn là giá trị mặc định")
    elif len(jwt_key) < JWT_SECRET_MIN_LENGTH:
        problems.append(f"JWT_SECRET_KEY phải dài ít nhất {JWT_SECRET_MIN_LENGTH} ký tự")
    return problems


DEV_DB_PASSWORD = "postax_password"  # the password committed in docker-compose.yml and in the DATABASE_URL default


def unsafe_database_problems(database_url: Optional[str]) -> list[str]:
    """Why this DATABASE_URL must not run outside development/test (empty list = fine). Never echoes the URL."""
    try:
        password = make_url(database_url or "").password
    except Exception:  # unparsable URL: report the variable, not its content
        return ["DATABASE_URL không hợp lệ"]
    if not password or password == DEV_DB_PASSWORD:
        return ["DATABASE_URL còn dùng mật khẩu cơ sở dữ liệu mặc định hoặc để trống"]
    return []


class Settings(BaseSettings):
    PROJECT_NAME: str = "PosTax - Hybrid Mobile POS & Tax Compliance System"
    ENVIRONMENT: str = "development"
    API_V1_STR: str = "/api/v1"

    # PostgreSQL Database URL
    DATABASE_URL: str = "postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db"

    # JWT & Auth Settings
    # Development default only; outside development/test the application does not start with it (`_refuse_dev_secrets`).
    JWT_SECRET_KEY: str = DEV_JWT_SECRET_KEY
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24  # 24 hours for daily cashier/staff shift

    # Origin được phép gọi API từ trình duyệt (CORS). Trống = không cho origin nào; app Android không dùng CORS.
    CORS_ORIGINS: list[str] = []
    # Địa chỉ công khai của API, dùng để dựng link đăng nhập trong email (không lấy từ header Host của request).
    PUBLIC_BASE_URL: str = "http://localhost:8002"

    # Thông báo đẩy FCM (HTTP v1). FCM_CREDENTIALS_FILE là đường dẫn tới file JSON của tài khoản dịch vụ Firebase (không
    # commit vào repo). Trống: không đẩy, thông báo vẫn lưu và xem được trong ứng dụng.
    FCM_CREDENTIALS_FILE: Optional[str] = None
    FCM_PUSH_INTERVAL_SECONDS: int = 5
    FCM_MAX_ATTEMPTS: int = 5

    # Đăng nhập bằng link qua email (magic link). SMTP_HOST trống: chỉ ghi link ra log (dev/test).
    MAGIC_LINK_EXPIRE_MINUTES: int = 15
    MAGIC_LINK_APP_SCHEME: str = "postax://login"  # deep link mở app Android
    SMTP_HOST: str = ""
    SMTP_PORT: int = 587
    SMTP_USER: str = ""
    SMTP_PASSWORD: str = ""
    SMTP_FROM: str = "PosTax <no-reply@pos-tax.vn>"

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

    # M11 e-invoice (ADR-M11-0001 9.1): NONE = no provider, no worker, registration answers 503.
    # Mock key: when empty only non-production environments run (falls back to the einvoice-mock dev key).
    EINVOICE_PROVIDER: str = "NONE"          # NONE | MOCK | SEPAY (MOCK is refused in production, D-0002-01)
    # SePay (ADR-M11-0002 7.3). No default base URL: outside production an empty value means the sandbox URL
    # (factory.py); production must name it. The secret key encrypts the stores' client secrets (AES-256-GCM, base64 of
    # 32 bytes); it has NO default except a fixed development key that is refused outside `development`.
    EINVOICE_SEPAY_BASE_URL: Optional[str] = None
    EINVOICE_SETUP_URL: str = "https://my.sepay.vn"  # onboarding link returned to the app (ADR-M11-0002 7.3)
    EINVOICE_SEPAY_MAX_RPS: int = 5         # requests per second per process
    EINVOICE_SEPAY_READ_TIMEOUT_SECONDS: float = 15.0
    EINVOICE_SECRET_KEY: Optional[str] = None
    EINVOICE_SECRET_KEY_ID: str = "k1"
    EINVOICE_SECRET_KEYS_OLD: str = ""       # "id:key,id2:key2": decrypt-only keys kept while rotating
    EINVOICE_MOCK_BASE_URL: str = "http://localhost:8090"  # http://einvoice-mock:8000 in Docker
    EINVOICE_MOCK_API_KEY: Optional[str] = None
    # Thông báo đẩy cho cảnh báo thuế (80% ngưỡng 1 tỷ, vượt ngưỡng, hạn hóa đơn điện tử, quý âm do trả hàng).
    TAX_ALERT_ENABLED: bool = True
    TAX_ALERT_SECONDS: int = 6 * 3600
    EINVOICE_WORKER_ENABLED: bool = True
    EINVOICE_WORKER_SECONDS: int = 15
    EINVOICE_BATCH_SIZE: int = 50
    EINVOICE_CONNECT_TIMEOUT_SECONDS: float = 3.0
    EINVOICE_READ_TIMEOUT_SECONDS: float = 10.0
    EINVOICE_POLL_MAX_HOURS: int = 2         # ADR-M11-0002 D-0002-07: a POLLING document older than this becomes UNKNOWN

    # Tax Threshold (Decree 141/2026/ND-CP) - 1 Billion VND
    TAX_ANNUAL_THRESHOLD: int = 1_000_000_000
    # M11 scope (owner decision 2026-11-18): PIT is computed on revenue only. The PROFIT_BASED engine stays in the
    # code but the service layer rejects it while this flag is False (needs exact input invoices, deferred).
    TAX_PROFIT_METHOD_ENABLED: bool = False

    # Trợ lý AI (M13). Mặc định chạy mô hình giả và kho văn bản giả: không cần khóa API, không tốn tiền.
    AI_LLM_PROVIDER: str = "fake"            # fake | anthropic | gemini (M13-R6 [NEEDS APPROVAL])
    AI_LLM_MODEL: str = "claude-haiku-5-5"   # model for the anthropic provider
    AI_LLM_TIMEOUT_SECONDS: float = 15.0     # one SDK retry, 2 calls per question → at most ~60 s per question
    ANTHROPIC_API_KEY: Optional[str] = None
    # Pinned instead of the "gemini-flash-lite-latest" alias so eval runs stay comparable
    AI_GEMINI_MODEL: str = "gemini-3.5-flash-lite"
    # Model for the answer step only (reasoning over law excerpts + figures); empty = same as AI_GEMINI_MODEL.
    # Measured 2026-11-12: flash-lite got 1/3 of reasoning answers right; try "gemini-3.5-flash" here.
    AI_GEMINI_ANSWER_MODEL: str = ""
    GEMINI_API_KEY: Optional[str] = None
    AI_RETRIEVER: str = "fake"               # fake | pgvector (R2)
    AI_EMBEDDING_URL: str = "http://localhost:8081"  # postax-embedding service; http://embedding:80 inside Docker
    AI_EMBEDDING_TIMEOUT_SECONDS: float = 30.0
    # Must match the model the `embedding` service runs (docker-compose EMBEDDING_MODEL) and the vectors stored in the
    # database; switching model means re-embedding the whole corpus (steps in evals/ai/compare_embeddings.py).
    AI_EMBEDDING_DIM: int = 1024             # AITeamVN/Vietnamese_Embedding: 1024, intfloat/multilingual-e5-base: 768
    AI_EMBEDDING_QUERY_PREFIX: str = ""      # e5 models are trained with "query: " before questions
    AI_EMBEDDING_PASSAGE_PREFIX: str = ""    # and "passage: " before documents
    AI_QUOTA_PER_MONTH: int = 100            # dùng khi gói chưa có aiQuotaPerMonth [NHÁP]
    AI_HISTORY_TURNS: int = 6                # N lượt lịch sử gần nhất (M13-R5) [NHÁP]
    AI_MAX_MESSAGE_CHARS: int = 1000
    AI_MAX_PLAN_STEPS: int = 4
    AI_RAG_TOP_K: int = 8                    # measured 2026-11-12 on docs.jsonl: hit@5 21/27, hit@8 23/27
    AI_RAG_MAX_CHUNKS: int = 10              # cap after fusing the results of up to 3 search queries (D-M13-20)
    # Measured 2026-11-08 (eval_retrieval): best cosine of answerable questions 0.42–0.7, off-topic ones up to 0.49.
    # The ranges overlap, so the threshold only drops clearly unrelated questions; the plan node refuses off-topic ones.
    AI_RAG_MIN_SCORE: float = 0.3

    @model_validator(mode="after")
    def _refuse_dev_secrets(self) -> "Settings":
        """BR-SEC-04: outside development/test the application does not start without real secrets. Messages name the
        variable only, never a value."""
        if not is_relaxed_environment(self.ENVIRONMENT):
            problems = unsafe_secret_problems(self.JWT_SECRET_KEY) + unsafe_database_problems(self.DATABASE_URL)
            if problems:
                raise ValueError(
                    f"Cấu hình không an toàn cho ENVIRONMENT={self.ENVIRONMENT} (BR-SEC-04): " + "; ".join(problems))
        return self

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )

    @model_validator(mode="after")
    def _no_fake_ai_in_production(self) -> "Settings":
        # A missing AI_* variable silently means "fake"; on the server that would show made-up answers as real ones
        fake = "fake" in (self.AI_LLM_PROVIDER.lower(), self.AI_RETRIEVER.lower())
        if fake and not is_relaxed_environment(self.ENVIRONMENT):  # same rule as the dev secrets (BR-SEC-04)
            raise ValueError(f"ENVIRONMENT={self.ENVIRONMENT} cần AI_LLM_PROVIDER và AI_RETRIEVER thật, không dùng 'fake'")
        return self


def load_settings(**values) -> Settings:
    """Build `Settings`. A validation error is re-raised as `RuntimeError` WITHOUT the input: pydantic's own error text
    echoes every submitted value, which would put secrets into the start-up log (BR-SEC-04)."""
    try:
        return Settings(**values)
    except ValidationError as exc:
        details = "; ".join(
            f"{'.'.join(str(p) for p in err['loc']) or 'settings'}: {err['msg']}" for err in exc.errors(include_input=False))
        raise RuntimeError(f"Cấu hình không hợp lệ: {details}") from None


settings = load_settings()
