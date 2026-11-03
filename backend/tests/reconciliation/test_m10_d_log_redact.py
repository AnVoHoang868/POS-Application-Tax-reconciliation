"""M10 round D, R3-05: the server's DETAIL line (column values) never reaches a log, caught with caplog."""
from __future__ import annotations

import logging
import traceback

import httpx
import pytest
from fastapi import FastAPI
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError

from app.core import log_redact
from app.core.errors import register_exception_handlers, sqlstate_of
from app.db import session as db_session_module

SECRET = "NGUYEN-VAN-KIEM-THU-0123456789"

DDL = ("CREATE TEMP TABLE m10_d_t (id int PRIMARY KEY, owner text UNIQUE, note text NOT NULL, "
       "amount int CHECK (amount > 0))")
CASES = {
    "23514": "INSERT INTO m10_d_t VALUES (1, :o, 'x', -5)",           # CHECK: Failing row contains (...)
    "23502": "INSERT INTO m10_d_t VALUES (2, :o, NULL, 5)",           # NOT NULL: Failing row contains (...)
    "23505": None,                                                                 # UNIQUE: Key (owner)=(...) already exists
}


async def _real_error(sqlstate: str) -> DBAPIError:
    async with db_session_module.AsyncSessionLocal() as db:
        await db.execute(text(DDL))
        if sqlstate == "23505":
            await db.execute(text("INSERT INTO m10_d_t VALUES (3, :o, 'x', 1)"), {"o": SECRET})
            statement = "INSERT INTO m10_d_t VALUES (4, :o, 'x', 1)"
        else:
            statement = CASES[sqlstate]
        with pytest.raises(DBAPIError) as exc:
            await db.execute(text(statement), {"o": SECRET})
        await db.rollback()
    await db_session_module.engine.dispose()
    return exc.value


@pytest.fixture(autouse=True)
def _installed():
    log_redact.install()
    yield


@pytest.mark.parametrize("sqlstate", ["23514", "23502", "23505"])
async def test_real_database_errors_carry_the_value_but_never_reach_the_log(sqlstate, caplog):
    error = await _real_error(sqlstate)
    assert sqlstate_of(error) == sqlstate
    assert SECRET in "".join(traceback.format_exception(error)), "premise: the chained asyncpg error carries the DETAIL value"
    caplog.set_level(logging.DEBUG)
    for name in ("uvicorn.error", "app.reconciliation.import", "app.core.errors", "app.reconciliation.rematch"):
        logging.getLogger(name).error("Exception in ASGI application", exc_info=error)
        logging.getLogger(name).error("failed: %s", error)
        logging.getLogger(name).error("failed: %s" % error)
    assert SECRET not in caplog.text
    assert "DETAIL" in caplog.text and log_redact.REDACTED in caplog.text      # the line is cut, not the whole record
    assert caplog.records


async def test_the_500_handler_logs_type_and_sqlstate_only(caplog):
    error = await _real_error("23514")
    app = FastAPI()
    register_exception_handlers(app)

    @app.get("/boom")
    async def boom():
        raise error

    caplog.set_level(logging.DEBUG)
    transport = httpx.ASGITransport(app=app, raise_app_exceptions=False)
    async with httpx.AsyncClient(transport=transport, base_url="http://t") as client:
        res = await client.get("/boom")
    assert res.status_code == 500 and res.json()["error"]["code"] == "INTERNAL_ERROR"
    assert SECRET not in res.text
    lines = [r.getMessage() for r in caplog.records if r.name == "app.core.errors"]
    assert len(lines) == 1 and "type=IntegrityError" in lines[0]
    assert "sqlstate=23514" in lines[0]
    assert SECRET not in caplog.text


class TestScrub:
    def test_detail_line_and_fragments(self):
        raw = ("null value in column \"note\" violates not-null constraint\n"
               "DETAIL:  Failing row contains (1, SECRET, null).\n"
               "[SQL: INSERT ...]\n[parameters: ('SECRET2',)]")
        out = log_redact.scrub_db_detail(raw)
        assert "SECRET" not in out and "[SQL: INSERT ...]" in out and "violates not-null constraint" in out

    def test_a_value_that_contains_a_newline_is_cut_to_the_end_of_the_block(self):
        raw = ("duplicate key value violates unique constraint \"u\"\n"
               "DETAIL:  Key (owner)=(line one\nline two SECRET) already exists.\n"
               "Traceback (most recent call last):\n  File \"x.py\", line 1, in f")
        out = log_redact.scrub_db_detail(raw)
        assert "SECRET" not in out and "line two" not in out
        assert "Traceback (most recent call last):" in out and 'File "x.py"' in out

    def test_key_pattern_without_a_detail_prefix(self):
        assert "SECRET" not in log_redact.scrub_db_detail("conflict: Key (code)=(SECRET) already exists.")
        assert "SECRET" not in log_redact.scrub_db_detail("Failing row contains (SECRET) in table")
        assert "SECRET" not in log_redact.scrub_db_detail("[parameters: ('SECRET',)]")

    def test_ordinary_text_is_untouched(self):
        line = "Import finished rows=12 duplicates=1"
        assert log_redact.scrub_db_detail(line) == line

    def test_filter_is_on_uvicorn_error_and_the_application_loggers(self):
        for name in ("uvicorn.error", "app.reconciliation.import", "app.reconciliation.rematch",
                     "app.reconciliation.manual", "app.core.errors"):
            assert any(isinstance(f, log_redact.RedactDbDetail) for f in logging.getLogger(name).filters), name
        log_redact.install()
        assert sum(isinstance(f, log_redact.RedactDbDetail) for f in logging.getLogger("uvicorn.error").filters) == 1
