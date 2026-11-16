"""Hàm chặn pytest ghi vào DB dev (tests/db_guard.py)."""
import pytest

from tests.db_guard import database_name_is_test_safe

BASE = "postgresql+asyncpg://user:pw@host:5432/"


@pytest.mark.parametrize("name", ["m11_20261116_104709_770", "m11_x", "postax_test"])
def test_test_database_names_are_accepted(name):
    assert database_name_is_test_safe(BASE + name)


@pytest.mark.parametrize("name", ["postax_db", "postax_seed", "postgres", "m12_x", "xm11_x", "postax_test2"])
def test_dev_and_unknown_database_names_are_rejected(name):
    assert not database_name_is_test_safe(BASE + name)


def test_missing_database_name_is_rejected():
    assert not database_name_is_test_safe("postgresql+asyncpg://user:pw@host:5432")
