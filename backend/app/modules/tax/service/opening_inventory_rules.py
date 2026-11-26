"""Pure rules of the opening inventory (01/BK-HTK list): item types, the line amount and the list size limit.

Shared by the service and by the API schemas, so the schemas depend on the service layer and never the reverse."""
from __future__ import annotations

from decimal import Decimal
from enum import StrEnum

from app.modules.tax.engine.rounding import round_half_up

MAX_ITEMS = 500


class ItemType(StrEnum):
    INVENTORY = "INVENTORY"
    MACHINE = "MACHINE"


def line_amount(quantity: Decimal, unit_value: int) -> int:
    """Line value = round half up of quantity x unit value (same rule as the BK-HTK book), rounded once per line."""
    return round_half_up(quantity * unit_value)
