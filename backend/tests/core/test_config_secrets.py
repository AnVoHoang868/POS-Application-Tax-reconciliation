"""BR-SEC-04: no default JWT secret outside development/test; error messages never contain a secret value."""
import pytest

from app.core.config import DEV_JWT_SECRET_KEY, Settings, is_relaxed_environment, load_settings

GOOD_JWT = "J" * 48
GOOD_DB_URL = "postgresql+asyncpg://postax_user:Xk9fQ2mL7vR4tZ8a@postgres:5432/postax_db"


def build(**overrides) -> Settings:
    """Settings that ignore the process environment and .env: only the given values count."""
    # A valid production config also names real AI parts: production refuses the fake ones (config._no_fake_ai_in_production)
    values = dict(ENVIRONMENT="production", JWT_SECRET_KEY=GOOD_JWT, AI_LLM_PROVIDER="gemini", AI_RETRIEVER="pgvector",
                  DATABASE_URL=GOOD_DB_URL)
    values.update(overrides)
    return load_settings(_env_file=None, **values)


@pytest.mark.parametrize("environment", ["development", "test", "Development"])
def test_relaxed_environments_run_with_defaults(environment):
    cfg = load_settings(_env_file=None, ENVIRONMENT=environment, JWT_SECRET_KEY=DEV_JWT_SECRET_KEY)
    assert is_relaxed_environment(cfg.ENVIRONMENT)


def test_production_accepts_a_real_secret():
    assert build().ENVIRONMENT == "production"


@pytest.mark.parametrize("value", [DEV_JWT_SECRET_KEY, "", "short-secret"])
def test_production_refuses_missing_or_default_secret(value):
    with pytest.raises(RuntimeError) as exc:
        build(JWT_SECRET_KEY=value)
    message = str(exc.value)
    assert "JWT_SECRET_KEY" in message and "BR-SEC-04" in message


@pytest.mark.parametrize("environment", ["staging", "production", "PRODUCTION", ""])
def test_every_non_development_environment_is_strict(environment):
    with pytest.raises(RuntimeError):
        build(ENVIRONMENT=environment, JWT_SECRET_KEY=DEV_JWT_SECRET_KEY)


def test_error_message_never_contains_a_secret_value():
    with pytest.raises(RuntimeError) as exc:
        build(JWT_SECRET_KEY="short-visible-leak-check")
    assert "short-visible-leak-check" not in str(exc.value)


@pytest.mark.parametrize("url", [
    "postgresql+asyncpg://postax_user:postax_password@postgres:5432/postax_db",  # committed dev password
    "postgresql+asyncpg://postax_user@postgres:5432/postax_db",                  # no password at all
    "not a url",
])
def test_production_refuses_default_or_missing_database_password(url):
    with pytest.raises(RuntimeError) as exc:
        build(DATABASE_URL=url)
    message = str(exc.value)
    assert "DATABASE_URL" in message and "BR-SEC-04" in message
    assert "postax_password" not in message


def test_development_keeps_the_default_database_password():
    cfg = load_settings(_env_file=None, ENVIRONMENT="development",
                        DATABASE_URL="postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db")
    assert is_relaxed_environment(cfg.ENVIRONMENT)
