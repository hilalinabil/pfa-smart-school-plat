"""Test token issuer: an RSA key pair and a real JWKS served over HTTP, like identity-service."""
import json
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
from jwt.algorithms import RSAAlgorithm

ISSUER = "identity-service"


class IdentityIssuerStub:
    def __init__(self):
        self.key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        self.kid = str(uuid.uuid4())
        jwk = json.loads(RSAAlgorithm.to_jwk(self.key.public_key()))
        jwks = json.dumps({"keys": [jwk | {"kid": self.kid, "use": "sig", "alg": "RS256"}]}).encode()

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(jwks)

            def log_message(self, *args):
                pass
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.jwks_uri = f"http://127.0.0.1:{self.server.server_port}/.well-known/jwks.json"

    def token(self, perms=(), departments=None, issuer=ISSUER, expires_in=600, key=None, kid=None):
        now = int(time.time())
        claims = {"sub": str(uuid.uuid4()), "iss": issuer, "iat": now, "exp": now + expires_in,
                  "email": "someone@univ.local", "roles": [], "perms": list(perms),
                  "scopes": {"department": departments} if departments else {}}
        return jwt.encode(claims, key or self.key, algorithm="RS256", headers={"kid": kid or self.kid})

    def close(self):
        self.server.shutdown()
