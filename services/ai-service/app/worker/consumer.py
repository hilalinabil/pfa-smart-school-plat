"""Kafka loop of the Ingestion Worker: consumer group ``ingestion-worker`` on ``document.events``.

At-least-once: the offset is committed only after the event was applied (or dead-lettered).
Events of one document share a key, hence a partition, hence an order.
"""
import logging
import threading
import time

from confluent_kafka import Consumer, KafkaError, Message, Producer

from app.config import Settings
from app.worker import metrics
from app.worker.envelope import MalformedEvent, parse_envelope
from app.worker.handler import EventHandler, TemporaryFailure

log = logging.getLogger(__name__)

SOURCE_TOPIC = "document.events"
GROUP_ID = "ingestion-worker"
DLT_TOPIC = f"{SOURCE_TOPIC}.{GROUP_ID}.dlt"


def kafka_consumer(settings: Settings) -> Consumer:
    return Consumer({
        "bootstrap.servers": settings.kafka_bootstrap_servers,
        "group.id": GROUP_ID,
        "client.id": "ingestion-worker",
        "enable.auto.commit": False,
        "auto.offset.reset": "earliest",
        # Indexing a large document (embedding many chunks) can take minutes.
        "max.poll.interval.ms": 900_000,
    })


def kafka_producer(settings: Settings) -> Producer:
    return Producer({
        "bootstrap.servers": settings.kafka_bootstrap_servers,
        "client.id": "ingestion-worker",
        "enable.idempotence": True,
        "acks": "all",
    })


class Worker:
    def __init__(self, settings: Settings, handler: EventHandler, consumer: Consumer, producer: Producer):
        self.settings = settings
        self.handler = handler
        self.consumer = consumer
        self.producer = producer
        self._stop = threading.Event()

    def stop(self) -> None:
        self._stop.set()

    def run(self) -> None:
        self.consumer.subscribe([SOURCE_TOPIC])
        log.info("Ingestion Worker consuming %s as %s", SOURCE_TOPIC, GROUP_ID)
        try:
            while not self._stop.is_set():
                message = self.consumer.poll(1.0)
                if message is None:
                    continue
                if message.error():
                    if message.error().code() != KafkaError._PARTITION_EOF:
                        log.warning("Kafka error: %s", message.error())
                    continue
                self.process(message)
                self.consumer.commit(message=message, asynchronous=False)
        finally:
            self.consumer.close()

    def process(self, message: Message) -> None:
        try:
            envelope = parse_envelope(message.value())
        except MalformedEvent as e:
            self._dead_letter(message, str(e))
            return
        delay = self.settings.worker_retry_backoff_seconds
        for attempt in range(1, self.settings.worker_max_attempts + 1):
            try:
                outcome = self.handler.handle(envelope)
                metrics.EVENTS.labels(envelope.event_type, outcome).inc()
                log.info("%s %s -> %s", envelope.event_type, envelope.event_id, outcome)
                return
            except MalformedEvent as e:
                self._dead_letter(message, str(e))
                return
            except TemporaryFailure as e:
                metrics.RETRIES.inc()
                if attempt == self.settings.worker_max_attempts:
                    log.error("%s %s: giving up after %d attempts (%s)", envelope.event_type,
                              envelope.event_id, attempt, e)
                    try:
                        self.handler.give_up(envelope, e)
                        metrics.EVENTS.labels(envelope.event_type, "gave-up").inc()
                    except Exception as final:
                        self._dead_letter(message, f"Gave up: {final}")
                    return
                log.warning("%s %s: attempt %d failed (%s); retrying in %.0fs", envelope.event_type,
                            envelope.event_id, attempt, e, delay)
                if self._stop.wait(delay):
                    raise SystemExit("Stopping during a retry; the event will be redelivered")
                delay *= 2

    def _dead_letter(self, message: Message, reason: str) -> None:
        log.error("Sending message at %s[%d]@%d to %s: %s", message.topic(), message.partition(),
                  message.offset(), DLT_TOPIC, reason)
        headers = list(message.headers() or []) + [("dlt-reason", reason.encode()),
                                                   ("dlt-original-offset", str(message.offset()).encode())]
        self.producer.produce(DLT_TOPIC, key=message.key(), value=message.value(), headers=headers)
        if self.producer.flush(10):
            raise RuntimeError("Could not write to the dead-letter topic")   # do not commit; crash
        metrics.DEAD_LETTERS.inc()
