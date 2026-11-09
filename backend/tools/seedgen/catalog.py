"""Static catalog for the grocery stores (spec 1.3). Pure data, no I/O.

Product names are generic descriptions (no brands). Barcodes use the GS1 in-store range 200-299,
so they can never collide with a real retail product. Every person, phone and account is fictitious.
"""
from __future__ import annotations

from dataclasses import dataclass

CATEGORIES = {
    "DK": "Đồ khô",
    "GV": "Gia vị",
    "DU": "Đồ uống",
    "SU": "Sữa, trứng",
    "BK": "Bánh kẹo",
    "DL": "Đông lạnh",
    "HM": "Hóa mỹ phẩm",
    "DD": "Đồ dùng",
}


@dataclass(frozen=True)
class SupplierDef:
    key: str
    name: str
    address: str
    delivery_weekdays: tuple[int, ...]  # Monday = 0
    pays_cash: bool  # small distributors collect cash on delivery


SUPPLIERS = [
    SupplierDef("S1", "Đại lý tạp hóa Phú Thịnh", "Chợ đầu mối Bình Điền, TP.HCM", (0, 3), True),
    SupplierDef("S2", "NPP nước giải khát Hưng Long", "KCN Tân Bình, TP.HCM", (1, 4), False),
    SupplierDef("S3", "NPP sữa và thực phẩm lạnh Bình An", "Quận 7, TP.HCM", (0, 2, 4), False),
    SupplierDef("S4", "Đại lý bánh kẹo Ngọc Mai", "Chợ Bình Tây, TP.HCM", (2, 5), True),
    SupplierDef("S5", "Công ty TNHH hóa mỹ phẩm Tân Tiến", "Quận 12, TP.HCM", (1,), False),
]


@dataclass(frozen=True)
class ItemDef:
    code: str
    name: str
    unit: str
    sell: int
    cost: int
    supplier: str
    shelf_days: int  # 0 = no expiry tracking
    weight: float  # relative chance to appear in a basket line
    multi: bool  # bought several at a time (noodles, cans)
    tet: float  # weight multiplier in the two weeks before Tết
    case: int  # import pack size

    @property
    def group(self) -> str:
        return self.code[:2]

    @property
    def track_expiry(self) -> bool:
        return self.shelf_days > 0


def _i(code, name, unit, sell, cost, supplier, shelf, weight, multi=False, tet=1.0, case=1) -> ItemDef:
    return ItemDef(code, name, unit, sell, cost, supplier, shelf, weight, multi, tet, case)


ITEMS: list[ItemDef] = [
    # Đồ khô
    _i("DK01", "Gạo ST25 túi 5kg", "túi", 175000, 152000, "S1", 0, 1.6, case=4),
    _i("DK02", "Gạo thơm túi 2kg", "túi", 62000, 54000, "S1", 0, 2.2, case=5),
    _i("DK03", "Mì tôm chua cay gói 75g", "gói", 4500, 3800, "S1", 0, 14, True, case=30),
    _i("DK04", "Mì ly thịt bằm 65g", "ly", 9000, 7600, "S1", 0, 5, True, case=24),
    _i("DK05", "Thùng mì tôm 30 gói", "thùng", 125000, 108000, "S1", 0, 1.0, tet=2.0, case=2),
    _i("DK06", "Miến dong gói 200g", "gói", 18000, 15000, "S1", 0, 1.5, tet=2.0, case=10),
    _i("DK07", "Phở khô gói 500g", "gói", 22000, 18500, "S1", 0, 1.2, case=10),
    _i("DK08", "Đường cát trắng 1kg", "gói", 26000, 22500, "S1", 0, 3, tet=1.8, case=10),
    _i("DK09", "Bột ngọt gói 400g", "gói", 32000, 27500, "S1", 0, 2, case=10),
    _i("DK10", "Muối i-ốt gói 500g", "gói", 6000, 4800, "S1", 0, 2, case=20),
    _i("DK11", "Cháo ăn liền gói 50g", "gói", 6000, 5000, "S1", 0, 3, True, case=30),
    _i("DK12", "Bún khô gói 400g", "gói", 20000, 17000, "S1", 0, 1, case=10),
    # Gia vị
    _i("GV01", "Nước mắm chai 500ml", "chai", 38000, 32000, "S1", 0, 3, tet=1.5, case=12),
    _i("GV02", "Dầu ăn chai 1L", "chai", 52000, 45500, "S1", 0, 4, tet=1.5, case=12),
    _i("GV03", "Dầu ăn chai 2L", "chai", 98000, 86000, "S1", 0, 1.5, tet=1.5, case=6),
    _i("GV04", "Nước tương chai 500ml", "chai", 18000, 15000, "S1", 0, 2.5, case=12),
    _i("GV05", "Tương ớt chai 250g", "chai", 14000, 11500, "S1", 0, 2.5, case=12),
    _i("GV06", "Hạt nêm gói 400g", "gói", 39000, 33500, "S1", 0, 2.5, tet=1.5, case=10),
    _i("GV07", "Tiêu xay hũ 50g", "hũ", 22000, 18000, "S1", 0, 1, case=12),
    _i("GV08", "Dầu hào chai 350g", "chai", 28000, 23500, "S1", 0, 1, case=12),
    _i("GV09", "Tương cà chai 250g", "chai", 15000, 12500, "S1", 0, 1, case=12),
    _i("GV10", "Giấm gạo chai 500ml", "chai", 10000, 8000, "S1", 0, 0.8, case=12),
    # Đồ uống
    _i("DU01", "Nước suối chai 500ml", "chai", 5000, 3700, "S2", 0, 12, True, case=24),
    _i("DU02", "Nước suối chai 1.5L", "chai", 10000, 7800, "S2", 0, 3, case=12),
    _i("DU03", "Nước ngọt cola lon 320ml", "lon", 10000, 8300, "S2", 0, 9, True, tet=3.0, case=24),
    _i("DU04", "Nước ngọt cam lon 320ml", "lon", 10000, 8300, "S2", 0, 5, True, tet=3.0, case=24),
    _i("DU05", "Trà xanh chai 455ml", "chai", 10000, 8200, "S2", 0, 8, True, case=24),
    _i("DU06", "Nước tăng lực lon 250ml", "lon", 12000, 9800, "S2", 0, 6, True, case=24),
    _i("DU07", "Bia lon 330ml", "lon", 17000, 14500, "S2", 0, 7, True, tet=3.0, case=24),
    _i("DU08", "Thùng bia 24 lon", "thùng", 375000, 340000, "S2", 0, 0.35, tet=6.0, case=5),
    _i("DU09", "Thùng nước ngọt 24 lon", "thùng", 215000, 192000, "S2", 0, 0.3, tet=6.0, case=5),
    _i("DU10", "Cà phê sữa lon 170ml", "lon", 12000, 9800, "S2", 0, 4, True, case=24),
    _i("DU11", "Nước yến lon 240ml", "lon", 12000, 9500, "S2", 0, 1.5, True, tet=3.0, case=24),
    _i("DU12", "Cà phê hòa tan hộp 20 gói", "hộp", 58000, 49000, "S2", 0, 1.2, case=12),
    # Sữa, trứng (theo dõi hạn dùng)
    _i("SU01", "Sữa tươi hộp 180ml", "hộp", 8000, 6700, "S3", 180, 10, True, case=48),
    _i("SU02", "Lốc sữa tươi 4 hộp 180ml", "lốc", 31000, 26500, "S3", 180, 4, case=12),
    _i("SU03", "Sữa chua hũ 100g", "hũ", 7000, 5600, "S3", 30, 7, True, case=48),
    _i("SU04", "Lốc sữa chua 4 hũ", "lốc", 27000, 22000, "S3", 30, 3, case=12),
    _i("SU05", "Sữa đặc lon 380g", "lon", 26000, 22000, "S3", 365, 3, tet=1.5, case=24),
    _i("SU06", "Sữa bột hộp 900g", "hộp", 420000, 375000, "S3", 540, 0.25, case=2),
    _i("SU07", "Sữa đậu nành hộp 200ml", "hộp", 7000, 5700, "S3", 150, 4, True, case=36),
    _i("SU08", "Thức uống lúa mạch hộp 180ml", "hộp", 8000, 6600, "S3", 240, 4, True, case=48),
    _i("SU09", "Trứng gà vỉ 10 quả", "vỉ", 32000, 27000, "S3", 21, 4, case=10),
    # Bánh kẹo (theo dõi hạn dùng)
    _i("BK01", "Bánh quy bơ gói 150g", "gói", 25000, 20000, "S4", 270, 2.5, tet=2.5, case=12),
    _i("BK02", "Bánh xốp gói 160g", "gói", 18000, 14500, "S4", 240, 2.5, case=12),
    _i("BK03", "Snack khoai tây gói 52g", "gói", 12000, 9500, "S4", 180, 6, True, case=24),
    _i("BK04", "Snack bắp gói 40g", "gói", 6000, 4600, "S4", 180, 5, True, case=30),
    _i("BK05", "Kẹo trái cây gói 150g", "gói", 15000, 11500, "S4", 365, 2, tet=3.0, case=12),
    _i("BK06", "Kẹo cao su vỉ", "vỉ", 5000, 3800, "S4", 365, 3, True, case=30),
    _i("BK07", "Bánh bông lan phủ sô-cô-la hộp 12 cái", "hộp", 55000, 45000, "S4", 270, 1.5, tet=3.0, case=8),
    _i("BK08", "Hộp bánh quy thập cẩm 454g", "hộp", 95000, 76000, "S4", 365, 0.3, tet=10.0, case=6),
    _i("BK09", "Mứt Tết hộp 500g", "hộp", 85000, 66000, "S4", 180, 0.03, tet=60.0, case=6),
    _i("BK10", "Bánh gạo gói 150g", "gói", 22000, 17500, "S4", 270, 2.5, case=12),
    # Đông lạnh (theo dõi hạn dùng)
    _i("DL01", "Xúc xích tiệt trùng gói 5 cây", "gói", 25000, 20500, "S3", 120, 3, case=20),
    _i("DL02", "Chả giò gói 500g", "gói", 65000, 54000, "S3", 90, 1, tet=2.0, case=10),
    _i("DL03", "Há cảo gói 500g", "gói", 58000, 48000, "S3", 90, 0.6, case=10),
    _i("DL04", "Cá viên gói 500g", "gói", 45000, 37000, "S3", 90, 1, case=10),
    # Hóa mỹ phẩm
    _i("HM01", "Bột giặt túi 800g", "túi", 42000, 35500, "S5", 0, 2.5, case=12),
    _i("HM02", "Nước giặt túi 2.2kg", "túi", 135000, 114000, "S5", 0, 1, case=6),
    _i("HM03", "Nước rửa chén chai 750g", "chai", 28000, 23500, "S5", 0, 3, case=12),
    _i("HM04", "Nước xả vải túi 1.5L", "túi", 75000, 63000, "S5", 0, 1, case=6),
    _i("HM05", "Dầu gội đầu chai 340g", "chai", 92000, 77000, "S5", 0, 1.2, case=6),
    _i("HM06", "Dây dầu gội 10 gói", "dây", 18000, 14500, "S5", 0, 2, case=20),
    _i("HM07", "Kem đánh răng tuýp 180g", "tuýp", 32000, 26500, "S5", 0, 2, case=12),
    _i("HM08", "Bàn chải đánh răng", "cái", 15000, 11000, "S5", 0, 1.2, case=12),
    _i("HM09", "Xà bông cục 90g", "cục", 14000, 11000, "S5", 0, 1.5, case=24),
    _i("HM10", "Nước lau sàn chai 1L", "chai", 39000, 32500, "S5", 0, 1, tet=2.0, case=12),
    _i("HM11", "Băng vệ sinh gói 8 miếng", "gói", 22000, 17500, "S5", 0, 1.5, case=24),
    _i("HM12", "Sữa tắm chai 500ml", "chai", 98000, 82000, "S5", 0, 0.6, case=6),
    # Đồ dùng
    _i("DD01", "Bật lửa ga", "cái", 5000, 3000, "S5", 0, 3, case=50),
    _i("DD02", "Pin tiểu AA vỉ 2 viên", "vỉ", 12000, 8500, "S5", 0, 1.2, case=20),
    _i("DD03", "Giấy vệ sinh lốc 10 cuộn", "lốc", 65000, 53000, "S5", 0, 2, tet=1.5, case=6),
    _i("DD04", "Khăn giấy rút gói 180 tờ", "gói", 18000, 14000, "S5", 0, 2, case=12),
    _i("DD05", "Túi đựng rác 3 cuộn", "bịch", 25000, 18500, "S5", 0, 1.2, case=12),
    _i("DD06", "Nhang trầm hộp", "hộp", 25000, 18000, "S5", 0, 1, tet=4.0, case=10),
    _i("DD07", "Bao lì xì xấp 10 cái", "xấp", 10000, 6500, "S5", 0, 0.03, tet=80.0, case=20),
    _i("DD08", "Ly nhựa dùng một lần 50 cái", "gói", 25000, 18000, "S5", 0, 0.8, tet=2.0, case=10),
]

ITEM_BY_CODE = {item.code: item for item in ITEMS}


def ean13_instore(n: int) -> str:
    """EAN-13 in the GS1 restricted-circulation range (prefix 200): never a real product code."""
    body = f"200{n:09d}"
    total = sum(int(d) * (3 if i % 2 else 1) for i, d in enumerate(body))
    return body + str((10 - total % 10) % 10)


# Fictitious customer names (no phone numbers are derived from real people)
LAST_NAMES = ["Nguyễn", "Trần", "Lê", "Phạm", "Hoàng", "Huỳnh", "Phan", "Võ", "Đặng", "Bùi", "Đỗ", "Hồ", "Ngô", "Dương"]
MIDDLE_NAMES = ["Văn", "Thị", "Minh", "Ngọc", "Thanh", "Hữu", "Thu", "Đức", "Kim", "Quốc", "Bảo", "Gia"]
FIRST_NAMES = ["An", "Bình", "Chi", "Dũng", "Giang", "Hà", "Hải", "Hạnh", "Hiếu", "Hoa", "Hùng", "Hương",
               "Khánh", "Lan", "Linh", "Long", "Mai", "Nam", "Nga", "Phúc", "Quân", "Tâm", "Thảo", "Trang",
               "Tuấn", "Vy", "Yến", "Sơn", "Lộc", "Nhung"]
