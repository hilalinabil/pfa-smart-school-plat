"""Startup steps shared by the AI Service and the Ingestion Worker."""
from app.config import Settings
from app.db.embedding_config import EmbeddingConfig, ensure_embedding_config
from app.db.migrate import migrate


def prepare_database(settings: Settings) -> None:
    conninfo = settings.database_url()
    migrate(conninfo, placeholders={"embedding_dimensions": settings.embedding_dimensions})
    ensure_embedding_config(conninfo, EmbeddingConfig(
        settings.embedding_provider, settings.embedding_model, settings.embedding_dimensions))
