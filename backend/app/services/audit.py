from __future__ import annotations

import uuid
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.audit import AuditLog


def audit(db: AsyncSession, *, store_id, user_id, module: str, action: str,
          entity: Optional[str] = None, entity_id=None, summary: Optional[str] = None,
          before: Optional[dict[str, Any]] = None, after: Optional[dict[str, Any]] = None,
          device_id: Optional[str] = None) -> None:
    """Append an OperationHistory row inside the caller's transaction (BR-SEC-05).

    `before` / `after` / `device_id` are optional (M9, ADR-M9-0001 D-12); older callers are unaffected.
    """
    db.add(AuditLog(
        store_id=store_id, user_id=user_id, function_module=module, action_type=action,
        target_entity=entity, target_id=str(entity_id) if entity_id is not None else None,
        changes_summary=summary, before_data=before, after_data=after,
        device_id=device_id[:100] if device_id else None,
    ))
