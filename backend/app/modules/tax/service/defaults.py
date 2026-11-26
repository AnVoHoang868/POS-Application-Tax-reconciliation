"""Giá trị mặc định của hồ sơ thuế (một nơi, dùng cho hồ sơ chưa lưu, PUT thiếu trường và schema)."""
from app.modules.tax.engine.codes import PitMethod, ProvisionalMode

DEFAULT_PIT_METHOD = PitMethod.REVENUE_PERCENT
DEFAULT_PROVISIONAL_MODE = ProvisionalMode.INDUSTRY_RATE_ON_REVENUE
DEFAULT_VAT_REDUCTION_ENABLED = False
DEFAULT_PIT_REDUCTION_ENABLED = True  # mặc định bật giảm 30% (spec 14.4, đã duyệt)
