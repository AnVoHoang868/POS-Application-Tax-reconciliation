"""Giá trị mặc định của hồ sơ thuế (một nơi, dùng cho hồ sơ chưa lưu, PUT thiếu trường và schema)."""
from app.modules.tax.engine.codes import PitMethod, ProvisionalMode

DEFAULT_PIT_METHOD = PitMethod.REVENUE_PERCENT
DEFAULT_PROVISIONAL_MODE = ProvisionalMode.INDUSTRY_RATE_ON_REVENUE
DEFAULT_VAT_REDUCTION_ENABLED = False
# On by default (spec 14.4): the 30% cut is a legal entitlement for a resident individual whose yearly revenue stays
# within 10 billion (it covers the whole 2026 and 2027 tax years, method-independent). If cumulative revenue passes the
# cap the engine drops the cut in that quarter and the difference is paid back, so over-claiming is self-correcting;
# the engine warns before (PIT_REDUCTION_NEAR_LIMIT) and at (PIT_REDUCTION_LOST) the cap.
DEFAULT_PIT_REDUCTION_ENABLED = True
