import psycopg
import pytest

from app.db.migrate import load_migrations, migrate


DIMS = {"embedding_dimensions": 768}


def test_applies_schema_once(conninfo):
    assert migrate(conninfo, placeholders=DIMS) == [1]
    assert migrate(conninfo, placeholders=DIMS) == []          # second start: nothing to do

    with psycopg.connect(conninfo) as conn:
        tables = {r[0] for r in conn.execute(
            "SELECT tablename FROM pg_tables WHERE schemaname = 'public'")}
        assert {"indexed_document", "document_chunk", "embedding_config", "outbox_event",
                "processed_event", "schema_migration"} <= tables
        dims = conn.execute("""
            SELECT atttypmod FROM pg_attribute
            WHERE attrelid = 'document_chunk'::regclass AND attname = 'embedding'""").fetchone()[0]
        assert dims == 768
        index = conn.execute("""
            SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_document_chunk_embedding'""").fetchone()[0]
        assert "hnsw" in index and "vector_cosine_ops" in index


def test_refuses_a_changed_migration(conninfo, tmp_path):
    (tmp_path / "V1__first.sql").write_text("CREATE TABLE t (id INT);")
    migrate(conninfo, tmp_path)
    (tmp_path / "V1__first.sql").write_text("CREATE TABLE t (id BIGINT);")
    with pytest.raises(RuntimeError, match="changed after it was applied"):
        migrate(conninfo, tmp_path)


def test_applies_new_files_in_version_order(conninfo, tmp_path):
    (tmp_path / "V2__second.sql").write_text("INSERT INTO t VALUES (2);")
    (tmp_path / "V1__first.sql").write_text("CREATE TABLE t (id INT);")
    assert migrate(conninfo, tmp_path) == [1, 2]
    (tmp_path / "V10__tenth.sql").write_text("INSERT INTO t VALUES (10);")
    assert migrate(conninfo, tmp_path) == [10]


def test_rejects_badly_named_files(tmp_path):
    (tmp_path / "v1-first.sql").write_text("SELECT 1;")
    with pytest.raises(ValueError, match="Badly named"):
        load_migrations(tmp_path)


def test_placeholders_are_replaced_and_required(conninfo, tmp_path):
    (tmp_path / "V1__first.sql").write_text(
        "CREATE EXTENSION IF NOT EXISTS vector; CREATE TABLE t (v vector(${embedding_dimensions}));")
    with pytest.raises(ValueError, match="embedding_dimensions"):
        migrate(conninfo, tmp_path)
    migrate(conninfo, tmp_path, {"embedding_dimensions": 3})
    with psycopg.connect(conninfo) as conn:
        conn.execute("INSERT INTO t VALUES ('[1,2,3]')")
