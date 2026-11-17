"""Schemas of `GET/PUT /tax/opening-inventory/{as_of_date}` (snake_case; money is an integer, quantity has 3 decimals)."""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from enum import Enum
from typing import Annotated, Optional

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StrictInt, field_serializer, model_validator

from app.core.errors import validation_error
from app.core.limits import MAX_MONEY_VND
from app.core.text import clean_text
from app.modules.tax.engine.rounding import round_half_up

MAX_ITEMS = 500
NAME_MAX, UNIT_MAX = 255, 50


class ItemType(str, Enum):
    INVENTORY = "INVENTORY"
    MACHINE = "MACHINE"


def _uuid7(value: uuid.UUID) -> uuid.UUID:
    if value.version != 7:
        raise ValueError("id phải là UUIDv7")
    return value


def _name(value: str) -> str:
    out = clean_text(value)
    if not out:
        raise ValueError("Không được để trống.")
    return out


def _unit(value: Optional[str]) -> Optional[str]:
    return clean_text(value)  # blank means "no unit"


def line_amount(quantity: Decimal, unit_value: int) -> int:
    """Line value = round half up of quantity x unit value (same rule as the BK-HTK book), rounded once per line."""
    return round_half_up(quantity * unit_value)


class OpeningItemIn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: Annotated[uuid.UUID, AfterValidator(_uuid7)]
    item_name: Annotated[str, Field(min_length=1, max_length=NAME_MAX), AfterValidator(_name)]
    unit: Annotated[Optional[str], Field(max_length=UNIT_MAX), AfterValidator(_unit)] = None
    # NUMERIC(18,3): at most 15 integer digits and 3 decimals; a 4th decimal is rejected, never rounded
    quantity: Annotated[Decimal, Field(gt=0, max_digits=18, decimal_places=3)]
    unit_value: Annotated[StrictInt, Field(ge=0, le=MAX_MONEY_VND)]
    type: ItemType

    @model_validator(mode="after")
    def _amount_in_range(self) -> "OpeningItemIn":
        # Keeps every line, and the sum of 500 lines, inside the JSON-safe integer range
        if line_amount(self.quantity, self.unit_value) > MAX_MONEY_VND:
            raise ValueError("Thành tiền của dòng vượt giới hạn")
        return self


class OpeningInventoryRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: Annotated[list[OpeningItemIn], Field(max_length=MAX_ITEMS)]

    @model_validator(mode="after")
    def _no_duplicates(self) -> "OpeningInventoryRequest":
        seen_ids: set[uuid.UUID] = set()
        seen_names: set[tuple[str, str]] = set()
        for index, item in enumerate(self.items):
            if item.id in seen_ids:
                raise validation_error(f"items.{index}.id", "id bị trùng trong yêu cầu")
            seen_ids.add(item.id)
            key = (item.type.value, item.item_name.casefold())
            if key in seen_names:
                raise validation_error(f"items.{index}.item_name", "Tên bị trùng trong cùng loại")
            seen_names.add(key)
        return self


class OpeningItemOut(BaseModel):
    id: uuid.UUID
    item_name: str
    unit: Optional[str]
    quantity: Decimal
    unit_value: int
    type: str
    amount: int

    @field_serializer("quantity")
    def _quantity(self, value: Decimal) -> str:
        return f"{value:.3f}"


class OpeningInventoryOut(BaseModel):
    as_of_date: date
    items: list[OpeningItemOut]
    total_inventory: int
    total_machine: int
    total_amount: int
