"""Connections to ai_db with the pgvector type registered."""
import psycopg
from pgvector.psycopg import register_vector
from psycopg_pool import ConnectionPool


def configure(conn: psycopg.Connection) -> None:
    register_vector(conn)


def connect(conninfo: str) -> psycopg.Connection:
    conn = psycopg.connect(conninfo)
    configure(conn)
    return conn


def create_pool(conninfo: str, max_size: int = 10) -> ConnectionPool:
    return ConnectionPool(conninfo, min_size=1, max_size=max_size, configure=configure,
                          open=True, kwargs={"connect_timeout": 5})
