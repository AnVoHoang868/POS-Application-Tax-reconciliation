from app.modules.tax_compliance.controller import router as tax_router
from app.modules.tax_compliance.service import TaxComplianceService

__all__ = ["tax_router", "TaxComplianceService"]
