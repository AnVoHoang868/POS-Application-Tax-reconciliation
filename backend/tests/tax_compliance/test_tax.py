import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_tax_categories_seeded(client: AsyncClient):
    res = await client.get("/api/v1/tax/categories")
    assert res.status_code == 200
    categories = res.json()["data"]
    assert len(categories) >= 4
    cat_ids = [c["id"] for c in categories]
    assert "DISTRIBUTION_GOODS" in cat_ids
    assert "SERVICES_CONSTRUCTION" in cat_ids
    assert "MANUFACTURING_TRANSPORT" in cat_ids
    assert "OTHER_ACTIVITIES" in cat_ids


@pytest.mark.asyncio
async def test_tax_calculation_and_xml_export(client: AsyncClient):
    # Preview tax calculation for 2026-Q3
    tax_calc_res = await client.get("/api/v1/tax/calculate?period=2026-Q3")
    assert tax_calc_res.status_code == 200
    calc_data = tax_calc_res.json()["data"]
    assert calc_data["period"] == "2026-Q3"
    assert "threshold_limit" in calc_data
    assert calc_data["threshold_limit"] == 1000000000

    # Finalize declaration
    decl_res = await client.post(
        "/api/v1/tax/declarations", json={"period": "2026-Q3"}
    )
    assert decl_res.status_code == 201
    decl_data = decl_res.json()["data"]
    decl_id = decl_data["id"]

    # Download XML export
    xml_res = await client.get(f"/api/v1/tax/declarations/{decl_id}/xml")
    assert xml_res.status_code == 200
    assert xml_res.headers["content-type"].startswith("application/xml")
    xml_text = xml_res.text
    assert "<HSoThueDTu" in xml_text
    assert "01_CNKD_2026-Q3" in xml_text
    assert "Nghị định 141/2026/NĐ-CP" in xml_text
