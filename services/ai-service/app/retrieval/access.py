"""What the caller may read, from the token claims only (README §7.2 step 4, §8.1).

Same rule as document-service ``CallerAccess.canRead`` (contracts/openapi/ai-service.yaml):
PUBLIC needs document:read:public or document:read:restricted; RESTRICTED needs
document:read:restricted and, when the chunk has a department, that department in
``scopes.department`` (a token without department scopes is not limited).
"""
from dataclasses import dataclass
from typing import Any

READ_PUBLIC = "document:read:public"
READ_RESTRICTED = "document:read:restricted"


@dataclass(frozen=True)
class CallerAccess:
    user_id: str
    permissions: frozenset[str]
    departments: frozenset[str]

    @classmethod
    def from_claims(cls, claims: dict[str, Any]) -> "CallerAccess":
        perms = claims.get("perms") or []
        scopes = claims.get("scopes") or {}
        departments = scopes.get("department") or [] if isinstance(scopes, dict) else []
        return cls(str(claims["sub"]),
                   frozenset(p for p in perms if isinstance(p, str)) if isinstance(perms, list) else frozenset(),
                   frozenset(d for d in departments if isinstance(d, str)) if isinstance(departments, list) else frozenset())

    @property
    def reads_public(self) -> bool:
        return READ_PUBLIC in self.permissions or READ_RESTRICTED in self.permissions

    @property
    def reads_restricted(self) -> bool:
        return READ_RESTRICTED in self.permissions

    @property
    def reads_anything(self) -> bool:
        return self.reads_public

    def can_read(self, visibility: str, department_code: str | None) -> bool:
        """Python twin of the SQL filter, used by tests to cross-check the query."""
        if visibility == "PUBLIC":
            return self.reads_public
        return self.reads_restricted and (department_code is None or not self.departments
                                          or department_code in self.departments)

    def sql_parameters(self) -> dict[str, Any]:
        return {"reads_public": self.reads_public, "reads_restricted": self.reads_restricted,
                "unscoped": not self.departments, "departments": sorted(self.departments)}
