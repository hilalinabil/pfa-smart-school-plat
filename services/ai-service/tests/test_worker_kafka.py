"""The whole Ingestion Worker (consumer loop + outbox publisher) against real Kafka and pgvector."""
import json
import threading
import time
import uuid

import pytest
from confluent_kafka import Consumer, Producer
from confluent_kafka.admin import AdminClient, NewTopic

from app.db.startup import prepare_database
from app.embeddings.factory import create_embeddings
from app.worker.consumer import DLT_TOPIC, SOURCE_TOPIC, Worker, kafka_consumer, kafka_producer
from app.worker.handler import EventHandler
from app.worker.outbox import RESULTS_TOPIC, OutboxPublisher
from tests.support import PDF, TXT, as_bytes, processing_requested, settings_for


@pytest.fixture
def running_worker(conninfo, tmp_path, kafka_bootstrap):
    admin = AdminClient({"bootstrap.servers": kafka_bootstrap})
    for future in admin.create_topics([NewTopic(t, num_partitions=1, replication_factor=1)
                                       for t in (SOURCE_TOPIC, RESULTS_TOPIC, DLT_TOPIC)]).values():
        try:
            future.result()
        except Exception as e:                      # already created by an earlier test
            if "TOPIC_ALREADY_EXISTS" not in str(e):
                raise
    settings = settings_for(conninfo, tmp_path, kafka_bootstrap_servers=kafka_bootstrap,
                            outbox_poll_seconds=0.2)
    prepare_database(settings)
    producer = kafka_producer(settings)
    worker = Worker(settings, EventHandler(settings, create_embeddings(settings)),
                    kafka_consumer(settings), producer)
    publisher = OutboxPublisher(settings.database_url(), producer, settings.outbox_poll_seconds)
    threads = [threading.Thread(target=worker.run, daemon=True),
               threading.Thread(target=publisher.run, daemon=True)]
    for t in threads:
        t.start()
    yield tmp_path, kafka_bootstrap
    worker.stop()
    publisher.stop()
    for t in threads:
        t.join(10)


def read_until(bootstrap, topic, predicate, timeout=60):
    consumer = Consumer({"bootstrap.servers": bootstrap, "group.id": f"test-{uuid.uuid4()}",
                         "auto.offset.reset": "earliest"})
    consumer.subscribe([topic])
    found = []
    deadline = time.monotonic() + timeout
    try:
        while time.monotonic() < deadline:
            message = consumer.poll(0.5)
            if message is None or message.error():
                continue
            if predicate(message):
                found.append(message)
                return found
    finally:
        consumer.close()
    raise AssertionError(f"Nothing matching on {topic} within {timeout}s")


def test_request_in_result_out(running_worker):
    storage, bootstrap = running_worker
    good = processing_requested(storage, "inscription-procedures/demande-de-releve-de-notes.txt", TXT)
    scanned = processing_requested(storage, "formulaires/attestation-scannee.pdf", PDF)
    producer = Producer({"bootstrap.servers": bootstrap})
    for event in (good, scanned):
        producer.produce(SOURCE_TOPIC, key=event["payload"]["documentId"].encode(), value=as_bytes(event))
    producer.produce(SOURCE_TOPIC, key=b"broken", value=b"{not json")
    producer.flush(10)

    def result_for(event, event_type):
        def match(message):
            body = json.loads(message.value())
            return body["payload"]["documentId"] == event["payload"]["documentId"] and body["eventType"] == event_type
        return match

    [indexed] = read_until(bootstrap, RESULTS_TOPIC, result_for(good, "DocumentIndexed"))
    assert indexed.key().decode() == good["payload"]["documentId"]          # keyed by documentId
    assert dict(indexed.headers())["eventType"] == b"DocumentIndexed"
    read_until(bootstrap, RESULTS_TOPIC, result_for(scanned, "DocumentProcessingFailed"))
    [dead] = read_until(bootstrap, DLT_TOPIC, lambda m: m.key() == b"broken")
    assert b"Unreadable envelope" in dict(dead.headers())["dlt-reason"]
