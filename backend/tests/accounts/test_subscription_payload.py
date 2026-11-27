"""`read_only` in the subscription payload follows the enforcement flag (no banner for a rule the server skips)."""
from datetime import datetime, timedelta, timezone

import pytest

from app.core.config import settings
from app.db.models.subscription import StoreSubscription
from app.services.subscription import to_payload


def _expired_trial() -> StoreSubscription:
    past = datetime.now(timezone.utc) - timedelta(days=1)
    return StoreSubscription(plan_code="TRIAL", status="TRIAL", source="MANUAL", trial_ends_at=past,
                             current_period_start=past - timedelta(days=14), current_period_end=past)


@pytest.mark.parametrize("enforce, expected", [(False, False), (True, True)])
def test_expired_store_is_read_only_only_when_enforced(monkeypatch, enforce, expected):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", enforce)
    payload = to_payload(_expired_trial())
    assert payload["status"] == "EXPIRED"
    assert payload["read_only"] is expected
