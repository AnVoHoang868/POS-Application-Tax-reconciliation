from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.audit import AuditLog


def audit(db: AsyncSession, *, store_id, user_id, module: str, action: str,
          entity: Optional[str] = None, entity_id=None, summary: Optional[str] = None) -> None:
    """Append an OperationHistory row inside the caller's transaction (BR-SEC-05)."""
    db.add(AuditLog(
        store_id=store_id, user_id=user_id, function_module=module, action_type=action,
        target_entity=entity, target_id=str(entity_id) if entity_id is not None else None,
        changes_summary=summary,
    ))
