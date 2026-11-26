"""SQLite tables of the mock. Timestamps are UTC ISO-8601 strings with a "Z" suffix (sort lexicographically)."""
from __future__ import annotations

from typing import Optional

from sqlalchemy import JSON, Integer, String, Text
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column


class Base(DeclarativeBase):
    pass


class Registration(Base):
    __tablename__ = "registrations"
    store_tax_code: Mapped[str] = mapped_column(String(30), primary_key=True)
    status: Mapped[str] = mapped_column(String(10), nullable=False)  # ACCEPTED | REJECTED
    registration_ref: Mapped[Optional[str]] = mapped_column(String(60), nullable=True)
    registered_at: Mapped[str] = mapped_column(String(30), nullable=False)
    message: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    data: Mapped[dict] = mapped_column(JSON, nullable=False, default=dict)


class Invoice(Base):
    __tablename__ = "invoices"
    provider_ref: Mapped[str] = mapped_column(String(60), primary_key=True)
    store_tax_code: Mapped[str] = mapped_column(String(30), nullable=False, index=True)
    kind: Mapped[str] = mapped_column(String(12), nullable=False)  # ORIGINAL | ADJUSTMENT | REPLACEMENT
    status: Mapped[str] = mapped_column(String(10), nullable=False)  # RECEIVED | ISSUED | ADJUSTED | REPLACED
    original_ref: Mapped[Optional[str]] = mapped_column(String(60), nullable=True)
    series: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    number: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    tax_authority_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    issued_at: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    received_at: Mapped[str] = mapped_column(String(30), nullable=False)
    sold_at: Mapped[str] = mapped_column(String(30), nullable=False, index=True)
    total_amount: Mapped[int] = mapped_column(Integer, nullable=False)  # VND; negative for ADJUSTMENT
    late_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    payload: Mapped[dict] = mapped_column(JSON, nullable=False)
    notices: Mapped[list] = mapped_column(JSON, nullable=False, default=list)


class SeriesCounter(Base):
    __tablename__ = "series_counters"
    key: Mapped[str] = mapped_column(String(60), primary_key=True)  # "<store_tax_code>:<series>"
    last_number: Mapped[int] = mapped_column(Integer, nullable=False, default=0)


class IdempotencyRecord(Base):
    """First response of every write call, replayed verbatim for the same key and body (422 included)."""
    __tablename__ = "idempotency_records"
    key: Mapped[str] = mapped_column(String(100), primary_key=True)
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)
    status_code: Mapped[int] = mapped_column(Integer, nullable=False)
    response: Mapped[dict] = mapped_column(JSON, nullable=False)


class FaultProfileRow(Base):
    __tablename__ = "fault_profile"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    data: Mapped[dict] = mapped_column(JSON, nullable=False)


class RequestLog(Base):
    __tablename__ = "request_log"
    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    at: Mapped[str] = mapped_column(String(30), nullable=False)
    method: Mapped[str] = mapped_column(String(8), nullable=False)
    path: Mapped[str] = mapped_column(String(200), nullable=False)
    status_code: Mapped[int] = mapped_column(Integer, nullable=False)
