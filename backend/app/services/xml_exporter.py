from __future__ import annotations

import xml.etree.ElementTree as ET
from datetime import datetime
from typing import TYPE_CHECKING
from xml.dom import minidom

if TYPE_CHECKING:
    from app.modules.tax_compliance.schemas import TaxCalculationResponse


def generate_form_01_cnkd_xml(
    calc: TaxCalculationResponse,
    tax_code: str = "0123456789",
    business_name: str = "HO KINH DOANH AN VO",
) -> str:
    """
    Generate standard XML declaration compliant with thuedientu.gdt.gov.vn
    Form 01/CNKD (Circular 40/2021/TT-BTC & Decree 141/2026/ND-CP).
    """
    root = ET.Element("HSoThueDTu", {
        "xmlns:xsi": "http://www.w3.org/2001/XMLSchema-instance",
        "phienBan": "2.0.0"
    })

    # Header / General Info
    tt_chung = ET.SubElement(root, "TTinChung")
    ET.SubElement(tt_chung, "maHSo").text = f"01_CNKD_{calc.period}"
    ET.SubElement(tt_chung, "tenHSo").text = "Tờ khai thuế đối với cá nhân kinh doanh (Mẫu 01/CNKD)"
    ET.SubElement(tt_chung, "kyKKhai").text = calc.period
    ET.SubElement(tt_chung, "loaiTKhai").text = "Chính thức"
    ET.SubElement(tt_chung, "ngayLapTKhai").text = datetime.now().strftime("%Y-%m-%d")
    ET.SubElement(tt_chung, "maSoThue").text = tax_code
    ET.SubElement(tt_chung, "tenNNT").text = business_name
    ET.SubElement(tt_chung, "quyDinhApDung").text = "Nghị định 141/2026/NĐ-CP & Thông tư 40/2021/TT-BTC"

    # Details: Section A (Doanh thu và Thuế tính trên doanh thu)
    ctieu = ET.SubElement(root, "CTieuTKhaiChinh")
    muc_a = ET.SubElement(ctieu, "MUC_A_DoanhThuVaThue")

    for item in calc.items:
        row = ET.SubElement(muc_a, "DongChiTieu")
        ET.SubElement(row, "Cot_09_NhomNganhNghe").text = item.col_09_industry
        ET.SubElement(row, "Cot_10_MaChiTieu").text = item.col_10_target_code
        ET.SubElement(row, "Cot_11_TongDoanhThu").text = str(item.col_11_gross_revenue)
        ET.SubElement(row, "Cot_12_DThuKhongChiuGTGT").text = str(item.col_12_non_taxable_vat_rev)
        ET.SubElement(row, "Cot_13_DThuThueSuat0").text = str(item.col_13_zero_rate_rev)
        ET.SubElement(row, "Cot_14_ThueGTGTPhaiNop").text = str(item.col_14_vat_due)
        ET.SubElement(row, "Cot_15_DThuChiuTNCN").text = str(item.col_15_taxable_pit_rev)
        ET.SubElement(row, "Cot_16_DThuDuocTru").text = str(item.col_16_deductible_rev)
        ET.SubElement(row, "Cot_17_ThueTNCNPhaiNop").text = str(item.col_17_pit_due)

    # Summary Section
    tong_hop = ET.SubElement(ctieu, "TongHopNghiaVu")
    ET.SubElement(tong_hop, "DoanhThuLuyKeNam").text = str(calc.year_to_date_gross_revenue)
    ET.SubElement(tong_hop, "NguongDoanhThuChiuThue").text = str(calc.threshold_limit)
    ET.SubElement(tong_hop, "TrangThaiVuotNguong").text = "1" if calc.is_above_threshold else "0"
    ET.SubElement(tong_hop, "TongThueGTGT").text = str(calc.total_vat_due)
    ET.SubElement(tong_hop, "TongThueTNCN").text = str(calc.total_pit_due)
    ET.SubElement(tong_hop, "TongThueDaKhauTruTaiNguon").text = str(calc.tax_withheld_total)
    ET.SubElement(tong_hop, "TongThuePhaiNopNganSach").text = str(calc.tax_payable)

    rough_string = ET.tostring(root, "utf-8")
    reparsed = minidom.parseString(rough_string)
    return reparsed.toprettyxml(indent="  ")
