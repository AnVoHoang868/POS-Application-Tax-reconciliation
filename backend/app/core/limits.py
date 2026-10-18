"""
Giới hạn giá trị nhập vào, chọn vừa kiểu cột DB và còn dư địa cộng dồn
(vượt cột thì asyncpg báo DataError → HTTP 500 thay vì lỗi dữ liệu).
"""
from decimal import Decimal

# Tiền VNĐ của một đơn giá / dòng / chứng từ: 10.000 tỷ, xa BIGINT (~9,2 × 10^18) và dưới 2^53 (an toàn cho JSON/JS)
MAX_MONEY_VND = 10_000_000_000_000

# Đơn giá (giá bán, giá nhập, giá vốn) của sản phẩm: bằng giới hạn `Money` của API sản phẩm (M2),
# để phiếu nhập không ghi được giá nhập / giá vốn mà PATCH /products sau đó từ chối
MAX_UNIT_PRICE_VND = 999_999_999_999

# Khóa BIGINT (id nhà cung cấp): giá trị lớn hơn làm asyncpg báo lỗi tràn int64
MAX_BIGINT_ID = 2**63 - 1

# Số lượng của một dòng chứng từ: 1 tỷ đơn vị (cột NUMERIC(18,3) chứa tới gần 10^15)
MAX_QUANTITY = Decimal("1000000000")

# Tồn tối đa của sản phẩm / lô / balance_after trong sổ kho = giới hạn cột NUMERIC(18,3)
MAX_STOCK_QUANTITY = Decimal("999999999999999.999")
