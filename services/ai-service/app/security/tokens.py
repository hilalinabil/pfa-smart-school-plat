"""Verification of the end user's access token, forwarded by the Assistant Service (README §7.2
step 4). Same rules as the Spring services: RS256 signature from the identity-service JWKS, issuer,
expiry. The JWKS is cached and refetched when a token carries an unknown ``kid`` (key rotation).
"""
import logging
from typing import Any

import jwt
from jwt import PyJWKClient

log = logging.getLogger(__name__)


class InvalidToken(Exception):
    pass


class TokenVerifier:
    def __init__(self, jwks_uri: str, issuer: str, leeway_seconds: int = 30):
        self.issuer = issuer
        self.leeway = leeway_seconds
        self._keys = PyJWKClient(jwks_uri, cache_keys=True, lifespan=300, timeout=5)

    def verify(self, token: str) -> dict[str, Any]:
        try:
            key = self._keys.get_signing_key_from_jwt(token).key
            return jwt.decode(token, key, algorithms=["RS256"], issuer=self.issuer, leeway=self.leeway,
                              options={"require": ["exp", "iss", "sub"], "verify_aud": False})
        except jwt.PyJWKClientConnectionError as e:
            log.warning("JWKS unreachable: %s", e)
            raise InvalidToken("Token cannot be verified right now") from e
        except jwt.PyJWTError as e:
            raise InvalidToken("Invalid or expired token") from e
