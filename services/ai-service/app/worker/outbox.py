"""Transactional outbox for document.processing.results (README §5 "Reliable event publishing").

``append`` runs in the caller's transaction; :class:`OutboxPublisher` sends committed rows. A row
sent but not yet marked as published (crash in between) is sent again: consumers deduplicate on
eventId, so that is harmless.
"""
import json
import logging
import threading
from typing import Any
from uuid import UUID

import psycopg
from confluent_kafka import KafkaException, Producer

from app.worker import metrics
from app.worker.envelope import new_envelope

log = logging.getLogger(__name__)

RESULTS_TOPIC = "document.processing.results"


def append(conn: psycopg.Connection, topic: str, key: str, event_type: str,
           payload: dict[str, Any], correlation_id: str | None) -> UUID:
    envelope = new_envelope(event_type, payload, correlation_id)
    conn.execute("""INSERT INTO outbox_event (id, topic, message_key, event_type, payload, created_at)
                    VALUES (%s, %s, %s, %s, %s, now())""",
                 (envelope["eventId"], topic, key, event_type, json.dumps(envelope, ensure_ascii=False)))
    return UUID(envelope["eventId"])


class OutboxPublisher:
    BATCH = 50

    def __init__(self, conninfo: str, producer: Producer, poll_seconds: float):
        self.conninfo = conninfo
        self.producer = producer
        self.poll_seconds = poll_seconds
        self._stop = threading.Event()

    def publish_pending(self) -> int:
        """Sends up to BATCH unpublished events; returns how many were published."""
        with psycopg.connect(self.conninfo) as conn:
            rows = conn.execute("""
                SELECT id, topic, message_key, event_type, payload FROM outbox_event
                WHERE published_at IS NULL ORDER BY created_at LIMIT %s
                FOR UPDATE SKIP LOCKED""", (self.BATCH,)).fetchall()
            published = 0
            for event_id, topic, key, event_type, payload in rows:
                errors: list[Exception] = []

                def on_delivery(err, _msg, errors=errors):
                    if err is not None:
                        errors.append(KafkaException(err))
                self.producer.produce(topic, key=key.encode(), value=payload.encode(),
                                      headers=[("eventType", event_type.encode())], on_delivery=on_delivery)
                remaining = self.producer.flush(10)
                if remaining or errors:
                    conn.execute("UPDATE outbox_event SET attempts = attempts + 1 WHERE id = %s", (event_id,))
                    log.warning("Outbox event %s not sent yet (%s); will retry", event_id,
                                errors[0] if errors else "timeout")
                    break                                   # keep order: retry this one first
                conn.execute("UPDATE outbox_event SET published_at = now() WHERE id = %s", (event_id,))
                metrics.RESULTS_PUBLISHED.labels(event_type).inc()
                published += 1
            return published

    def delete_published(self, older_than_days: int = 7) -> int:
        with psycopg.connect(self.conninfo) as conn:
            return conn.execute("""DELETE FROM outbox_event WHERE published_at < now() - make_interval(days => %s)""",
                                (older_than_days,)).rowcount

    def run(self) -> None:
        cycles = 0
        while not self._stop.is_set():
            try:
                while self.publish_pending() == self.BATCH:
                    pass
                cycles += 1
                if cycles % 3600 == 0:
                    self.delete_published()
            except Exception:                                   # keep the thread alive
                log.exception("Outbox publishing failed; retrying")
            self._stop.wait(self.poll_seconds)

    def stop(self) -> None:
        self._stop.set()
