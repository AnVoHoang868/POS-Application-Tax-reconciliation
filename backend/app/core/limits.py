"""
Giới hạn giá trị nhập vào, chọn vừa kiểu cột DB và còn dư địa cộng dồn
(vượt cột thì asyncpg báo DataError → HTTP 500 thay vì lỗi dữ liệu).
"""
from decimal import Decimal

# Tiền VNĐ của một đơn giá / dòng / chứng từ: 10.000 tỷ, xa BIGINT (~9,2 × 10^18) và dưới 2^53 (an toàn cho JSON/JS)
MAX_MONEY_VND = 10_000_000_000_000

# Số lượng của một dòng chứng từ: 1 tỷ đơn vị (cột NUMERIC(18,3) chứa tới gần 10^15)
MAX_QUANTITY = Decimal("1000000000")

# Tồn tối đa của sản phẩm / lô / balance_after trong sổ kho = giới hạn cột NUMERIC(18,3)
MAX_STOCK_QUANTITY = Decimal("999999999999999.999")
