"""Engine thuần: không import module bị cấm (ADR 2.2), không dùng đồng hồ/float/round, làm tròn khớp ledger."""

import ast
from decimal import Decimal
from pathlib import Path

import pytest

import app.modules.tax.engine as engine_pkg
from app.modules.tax.engine.rounding import round_half_up
from app.services.ledger import round_vnd

ENGINE_DIR = Path(engine_pkg.__file__).parent
ENGINE_FILES = sorted(ENGINE_DIR.glob("*.py"))
ALLOWED_STDLIB = {
    "__future__", "calendar", "collections", "dataclasses", "datetime", "decimal", "enum", "typing",
}
ENGINE_PREFIX = "app.modules.tax.engine"
FORBIDDEN_CALLS = {"print", "open", "input", "round", "time"}


def _imported_modules(path: Path) -> list[str]:
    modules: list[str] = []
    for node in ast.walk(ast.parse(path.read_text(encoding="utf-8"))):
        if isinstance(node, ast.Import):
            modules += [alias.name for alias in node.names]
        elif isinstance(node, ast.ImportFrom):
            assert node.level == 0, f"{path.name}: import tương đối"
            modules.append(node.module or "")
    return modules


def test_engine_files_are_found():
    assert {"compute.py", "types.py", "rounding.py", "periods.py"} <= {p.name for p in ENGINE_FILES}


@pytest.mark.parametrize("path", ENGINE_FILES, ids=lambda p: p.name)
def test_engine_imports_only_stdlib_and_itself(path):
    for module in _imported_modules(path):
        root = module.split(".")[0]
        allowed = root in ALLOWED_STDLIB or module == ENGINE_PREFIX or module.startswith(ENGINE_PREFIX + ".")
        assert allowed, f"{path.name} import {module} bị cấm"


@pytest.mark.parametrize("path", ENGINE_FILES, ids=lambda p: p.name)
def test_engine_has_no_clock_float_or_io(path):
    tree = ast.parse(path.read_text(encoding="utf-8"))
    for node in ast.walk(tree):
        if isinstance(node, ast.Call) and isinstance(node.func, ast.Name):
            assert node.func.id not in FORBIDDEN_CALLS | {"float"}, f"{path.name}: gọi {node.func.id}"
        if isinstance(node, ast.Constant):
            assert not isinstance(node.value, float), f"{path.name}: hằng float {node.value}"
        if isinstance(node, ast.Attribute) and node.attr in {"now", "today", "utcnow"}:
            raise AssertionError(f"{path.name}: đọc đồng hồ hệ thống qua .{node.attr}")


@pytest.mark.parametrize(
    "text",
    ["0", "0.4", "0.5", "0.49999", "1.5", "2.5", "10000000.5", "-0.5", "-1.5", "-2.5", "999999999999.5", "123.456"],
)
def test_round_half_up_matches_ledger_round_vnd(text):
    value = Decimal(text)
    assert round_half_up(value) == round_vnd(value)


def test_round_half_up_is_half_up_away_from_zero_not_bankers():
    assert [round_half_up(Decimal(x)) for x in ("0.5", "1.5", "2.5", "-0.5")] == [1, 2, 3, -1]


