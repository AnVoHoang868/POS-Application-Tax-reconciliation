"""Che tham số tìm kiếm `q` của `GET /bank-transactions` khỏi nhật ký truy cập (SPEC M10 7.4, Q-M10-29, R-09).

`q` có thể chứa tên người hay nội dung chuyển khoản; nó nằm trong URL nên uvicorn ghi vào dòng truy cập. Bộ lọc thay giá
trị bằng `[REDACTED]` trước khi bản ghi được xuất. Cài đặt một lần ở `create_app`.
"""
from __future__ import annotations

import logging
import re
import traceback
from urllib.parse import unquote_plus


def _mask_pair(pair: str) -> str:
    name, sep, _ = pair.partition("=")
    # The key is compared AFTER percent-decoding: `?%71=...` is the same parameter as `?q=...` (L-3).
    if sep and unquote_plus(name).strip().lower() == "q":
        return f"{name}=[REDACTED]"
    return pair


def redact_q(path: str) -> str:
    base, mark, rest = path.partition("?")
    if not mark:
        return path
    query, hash_mark, fragment = rest.partition("#")
    masked = "&".join(_mask_pair(pair) for pair in query.split("&"))
    return f"{base}?{masked}{hash_mark}{fragment}"


class RedactSearchQuery(logging.Filter):
    def filter(self, record: logging.LogRecord) -> bool:
        args = record.args
        if isinstance(args, tuple) and len(args) >= 3 and isinstance(args[2], str):
            record.args = (*args[:2], redact_q(args[2]), *args[3:])
        return True


def install() -> None:
    logger = logging.getLogger("uvicorn.access")
    if not any(isinstance(f, RedactSearchQuery) for f in logger.filters):
        logger.addFilter(RedactSearchQuery())
    install_db_detail_filter()


# ---------------------------------------------------------------- Postgres DETAIL lines (R3-05)
# `hide_parameters=True` hides SQLAlchemy bind values, but asyncpg's own message carries the server's DETAIL line
# ("Failing row contains (...)", "Key (col)=(value) already exists.") and that holds column values.
_DETAIL_LINE = re.compile(r"^(\s*)DETAIL:.*$")
_VALUE_FRAGMENTS = (
    re.compile(r"Failing row contains.*", re.IGNORECASE),
    re.compile(r"Key \([^)]*\)=\(.*", re.IGNORECASE),
    re.compile(r"\[?parameters:.*", re.IGNORECASE),
)
# A line that ends the (possibly multi-line, a value may contain a newline) DETAIL block.
_BLOCK_END = re.compile(r"^(\[SQL|\(Background on this error|Traceback|The above exception|During handling|\s+File \"|"
                        r"[\w.]+(Error|Exception|Violation)\b|\s*$)")
REDACTED = "[REDACTED]"


def scrub_db_detail(text: str) -> str:
    out: list[str] = []
    skipping = False
    for line in text.split("\n"):
        if skipping and not _BLOCK_END.match(line):
            continue                       # continuation of a DETAIL value that contained a newline
        skipping = False
        match = _DETAIL_LINE.match(line)
        if match:
            out.append(f"{match.group(1)}DETAIL: {REDACTED}")
            skipping = True
            continue
        for pattern in _VALUE_FRAGMENTS:
            line, count = pattern.subn(REDACTED, line)
            if count:
                skipping = True
        out.append(line)
    return "\n".join(out)


class RedactDbDetail(logging.Filter):
    """Cuts the DETAIL block and the value fragments from the message and from the formatted traceback."""

    def filter(self, record: logging.LogRecord) -> bool:
        try:
            message = record.getMessage()
        except Exception:      # pragma: no cover - a broken record is passed through untouched
            return True
        scrubbed = scrub_db_detail(message)
        if scrubbed != message:
            record.msg, record.args = scrubbed, None
        if record.exc_info and record.exc_info[0] is not None and not record.exc_text:
            record.exc_text = scrub_db_detail("".join(traceback.format_exception(*record.exc_info)).rstrip("\n"))
        elif record.exc_text:
            record.exc_text = scrub_db_detail(record.exc_text)
        return True


_DETAIL_LOGGERS = ("uvicorn", "uvicorn.error", "sqlalchemy", "app", "postax")


def install_db_detail_filter() -> None:
    """On the uvicorn loggers and on every application logger that exists now (module loggers do not inherit
    a parent's filters, so each `app.*` logger gets its own)."""
    names = set(_DETAIL_LOGGERS) | {n for n in logging.root.manager.loggerDict if n.split(".")[0] in ("app", "postax")}
    for name in names:
        logger = logging.getLogger(name)
        if not any(isinstance(f, RedactDbDetail) for f in logger.filters):
            logger.addFilter(RedactDbDetail())
