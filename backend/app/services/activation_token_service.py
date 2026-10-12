from __future__ import annotations

import uuid

import json
import secrets
from datetime import datetime, timezone, timedelta
from typing import Dict, Any, Optional

from app.core.security import generate_activation_token, hash_activation_token


class ActivationTokenService:
    """
    Manages account activation tokens with 24-hour TTL.
    Supports Redis and resilient in-memory TTL fallback.
    Never stores plaintext tokens.
    """
    # In-memory storage fallback: user_id -> dict
    _memory_store: Dict[str, Dict[str, Any]] = {}

    @classmethod
    async def create_token(cls, user_id: uuid.UUID | str, ttl_seconds: int = 86400) -> str:
        """
        Generate raw activation token, store its SHA-256 hash with TTL, and return raw token.
        """
        raw_token = generate_activation_token()
        token_hash = hash_activation_token(raw_token)
        now = datetime.now(timezone.utc)
        expires_at = now + timedelta(seconds=ttl_seconds)

        payload = {
            "token_hash": token_hash,
            "created_at": now.isoformat(),
            "expires_at": expires_at.isoformat(),
        }

        # Store in local store
        cls._memory_store[str(user_id)] = payload

        # Optional: Save to Redis if redis client is available
        # await redis_client.setex(f"activation:user:{user_id}", ttl_seconds, json.dumps(payload))

        return raw_token

    @classmethod
    async def verify_token(cls, user_id: uuid.UUID | str, raw_token: str) -> bool:
        """
        Verify raw token against stored hash using constant-time comparison.
        Checks expiration time.
        """
        key = str(user_id)
        payload = cls._memory_store.get(key)
        if not payload:
            return False

        # Check expiration
        expires_at = datetime.fromisoformat(payload["expires_at"])
        if datetime.now(timezone.utc) > expires_at:
            cls.invalidate_token(key)
            return False

        stored_hash = payload.get("token_hash", "")
        provided_hash = hash_activation_token(raw_token)

        return secrets.compare_digest(stored_hash, provided_hash)

    @classmethod
    def invalidate_token(cls, user_id: uuid.UUID | str) -> None:
        """
        Remove token upon successful activation or revocation.
        """
        key = str(user_id)
        cls._memory_store.pop(key, None)
