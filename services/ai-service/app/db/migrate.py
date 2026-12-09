"""Minimal versioned SQL migrations for ai_db (the Flyway equivalent of the Java services).

Files ``app/db/migrations/V<n>__<name>.sql`` are applied once, in order, each in its own
transaction. A PostgreSQL advisory lock serialises the AI Service and the Ingestion Worker,
which both call :func:`migrate` at startup. An applied file must never change: its checksum is
recorded and checked.

Placeholders ``${name}`` (like Flyway's) are replaced before running, e.g.
``${embedding_dimensions}``. The checksum is taken on the file as written, so the same file
applied with other values is not "changed".
"""
import hashlib
import logging
import re
from dataclasses import dataclass
from pathlib import Path

import psycopg

log = logging.getLogger(__name__)

MIGRATIONS_DIR = Path(__file__).parent / "migrations"
_FILE_PATTERN = re.compile(r"^V(\d+)__([a-z0-9_]+)\.sql$")
_LOCK_ID = 0x5F_A1_DB_01   # arbitrary constant, unique to ai_db migrations


@dataclass(frozen=True)
class Migration:
    version: int
    name: str
    sql: str

    @property
    def checksum(self) -> str:
        return hashlib.sha256(self.sql.encode()).hexdigest()


def load_migrations(directory: Path = MIGRATIONS_DIR) -> list[Migration]:
    migrations = []
    for path in directory.iterdir():
        if path.suffix != ".sql":
            continue
        match = _FILE_PATTERN.match(path.name)
        if not match:
            raise ValueError(f"Badly named migration file: {path.name}")
        migrations.append(Migration(int(match[1]), match[2], path.read_text(encoding="utf-8")))
    migrations.sort(key=lambda m: m.version)
    versions = [m.version for m in migrations]
    if len(versions) != len(set(versions)):
        raise ValueError(f"Duplicate migration versions in {directory}")
    return migrations


_PLACEHOLDER = re.compile(r"\$\{([a-z_]+)\}")


def render(sql: str, placeholders: dict[str, object]) -> str:
    def value(match: re.Match) -> str:
        if match[1] not in placeholders:
            raise ValueError(f"No value for migration placeholder ${{{match[1]}}}")
        return str(placeholders[match[1]])
    return _PLACEHOLDER.sub(value, sql)


def migrate(conninfo: str, directory: Path = MIGRATIONS_DIR,
            placeholders: dict[str, object] | None = None) -> list[int]:
    """Apply pending migrations; return the versions applied by this call."""
    placeholders = placeholders or {}
    migrations = load_migrations(directory)
    applied_now: list[int] = []
    with psycopg.connect(conninfo, autocommit=True) as conn:
        conn.execute("SELECT pg_advisory_lock(%s)", (_LOCK_ID,))
        try:
            conn.execute("""
                CREATE TABLE IF NOT EXISTS schema_migration (
                    version    INT PRIMARY KEY,
                    name       VARCHAR(200) NOT NULL,
                    checksum   CHAR(64)     NOT NULL,
                    applied_at TIMESTAMPTZ  NOT NULL DEFAULT now()
                )""")
            done = dict(conn.execute("SELECT version, checksum FROM schema_migration").fetchall())
            for migration in migrations:
                if migration.version in done:
                    if done[migration.version].strip() != migration.checksum:
                        raise RuntimeError(
                            f"Migration V{migration.version}__{migration.name} changed after it "
                            "was applied; add a new migration instead")
                    continue
                with conn.transaction():
                    conn.execute(render(migration.sql, placeholders))
                    conn.execute(
                        "INSERT INTO schema_migration (version, name, checksum) VALUES (%s, %s, %s)",
                        (migration.version, migration.name, migration.checksum))
                log.info("Applied migration V%s__%s", migration.version, migration.name)
                applied_now.append(migration.version)
        finally:
            conn.execute("SELECT pg_advisory_unlock(%s)", (_LOCK_ID,))
    return applied_now
