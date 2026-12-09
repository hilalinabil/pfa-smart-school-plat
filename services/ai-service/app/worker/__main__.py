"""Ingestion Worker entry point: ``python -m app.worker``."""
import logging
import signal
import threading

from prometheus_client import start_http_server

from app.config import get_settings
from app.db.startup import prepare_database
from app.embeddings.factory import create_embeddings
from app.logging_setup import setup_logging
from app.worker.consumer import Worker, kafka_consumer, kafka_producer
from app.worker.handler import EventHandler
from app.worker.outbox import OutboxPublisher

log = logging.getLogger("app.worker")


def main() -> None:
    setup_logging()
    settings = get_settings()
    embeddings = create_embeddings(settings)
    prepare_database(settings)

    producer = kafka_producer(settings)
    publisher = OutboxPublisher(settings.database_url(), producer, settings.outbox_poll_seconds)
    worker = Worker(settings, EventHandler(settings, embeddings), kafka_consumer(settings), producer)

    def shutdown(signum, _frame):
        log.info("Signal %s: stopping", signum)
        worker.stop()
        publisher.stop()
    signal.signal(signal.SIGTERM, shutdown)
    signal.signal(signal.SIGINT, shutdown)

    start_http_server(settings.worker_metrics_port)        # /metrics (Prometheus, healthcheck)
    threading.Thread(target=publisher.run, name="outbox-publisher", daemon=True).start()
    log.info("Embedding model %s (%s)", settings.embedding_model, settings.embedding_provider)
    worker.run()
    producer.flush(10)


if __name__ == "__main__":
    main()
