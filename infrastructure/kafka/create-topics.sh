#!/bin/sh
# Creates the Kafka topics from README §5 "Event contracts".
# Idempotent: safe to run on every `docker compose up` (--if-not-exists).
set -eu

BOOTSTRAP="${KAFKA_BOOTSTRAP_SERVERS:-kafka:9092}"
PARTITIONS="${KAFKA_TOPIC_PARTITIONS:-3}"
REPLICATION="${KAFKA_TOPIC_REPLICATION_FACTOR:-1}"

for topic in \
  identity.events \
  user.events \
  notification.commands \
  document.events \
  document.processing.results \
  request.events \
  assistant.events
do
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$topic" --partitions "$PARTITIONS" --replication-factor "$REPLICATION"
done

# Dead-letter topics: <source topic>.<consumer group>.dlt (messages a consumer gave up on).
for topic in \
  user.events.identity-service.dlt \
  identity.events.user-service.dlt \
  document.processing.results.document-service.dlt \
  document.events.ingestion-worker.dlt \
  notification.commands.notification-service.dlt \
  identity.events.notification-service.dlt \
  document.events.notification-service.dlt \
  document.processing.results.notification-service.dlt \
  identity.events.audit-service.dlt \
  user.events.audit-service.dlt \
  document.events.audit-service.dlt \
  request.events.audit-service.dlt \
  user.events.request-service.dlt \
  identity.events.request-service.dlt \
  request.events.notification-service.dlt \
  assistant.events.audit-service.dlt \
  identity.events.reporting-service.dlt \
  user.events.reporting-service.dlt \
  document.events.reporting-service.dlt \
  document.processing.results.reporting-service.dlt \
  request.events.reporting-service.dlt \
  assistant.events.reporting-service.dlt
do
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$topic" --partitions 1 --replication-factor "$REPLICATION"
done

echo "Topics:"
/opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --list
