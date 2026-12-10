#!/usr/bin/env python3
"""Dead-letter topics: see what consumers gave up on, and replay it once the cause is fixed.

Every consumer of the platform retries a failing message with back-off, then parks it on
<topic>.<consumer group>.dlt so the partition keeps moving (README §5, docs/phase-7-notifications-audit.md).
This tool works on those topics:

    python3 scripts/dlt.py                      # list the dead-letter topics: total, replayed, pending
    python3 scripts/dlt.py show TOPIC [--limit N] [--full]
                                                # pending messages: key, event, reason (--full: whole value)
    python3 scripts/dlt.py replay TOPIC [--dry-run]
                                                # send the pending messages back to the original topic

Replaying is safe: every consumer is idempotent (it skips event IDs it already processed), and a
message that still fails is simply parked again. Each message is replayed once: the position is
kept by the consumer group "dlt-replay" and committed only after the messages were re-published.

Runs inside the ingestion-worker container (it has the Kafka client and the network): when
started on the host, it re-runs itself there through `docker compose exec`.
"""
import argparse
import json
import os
import subprocess
import sys

REPLAY_GROUP = "dlt-replay"
# Header names that describe the failure (Spring Kafka DeadLetterPublishingRecoverer, ingestion worker).
REASON_HEADERS = ("kafka_dlt-exception-message", "dlt-reason")
DLT_HEADER_PREFIXES = ("kafka_dlt-", "dlt-")

try:
    from confluent_kafka import Consumer, KafkaError, KafkaException, Producer, TopicPartition
    from confluent_kafka.admin import AdminClient
except ImportError:                         # on the host: run inside the container instead
    if os.environ.get("DLT_IN_CONTAINER"):
        sys.exit("confluent-kafka is missing in the container")
    with open(__file__, "rb") as source:
        result = subprocess.run(["docker", "compose", "exec", "-T", "-e", "DLT_IN_CONTAINER=1", "ingestion-worker",
                                 "python", "-", *sys.argv[1:]], input=source.read())
    sys.exit(result.returncode)

BOOTSTRAP = os.environ.get("KAFKA_BOOTSTRAP_SERVERS", "kafka:9092")


def original_topic(dlt: str) -> str:
    """<topic>.<group>.dlt -> <topic> (topic names contain dots, group names do not)."""
    return dlt.rsplit(".", 2)[0]


def dead_letter_topics() -> list[str]:
    metadata = AdminClient({"bootstrap.servers": BOOTSTRAP}).list_topics(timeout=10)
    return sorted(t for t in metadata.topics if t.endswith(".dlt"))


def partitions(consumer: Consumer, topic: str) -> list[int]:
    metadata = consumer.list_topics(topic, timeout=10).topics.get(topic)
    if metadata is None or metadata.error is not None:
        sys.exit(f"Unknown topic {topic}")
    return sorted(metadata.partitions)


def new_consumer(group: str) -> Consumer:
    return Consumer({"bootstrap.servers": BOOTSTRAP, "group.id": group, "enable.auto.commit": False,
                     "auto.offset.reset": "earliest", "enable.partition.eof": True})


def positions(consumer: Consumer, topic: str):
    """Per partition: (low, high, replayed-up-to)."""
    parts = partitions(consumer, topic)
    committed = {tp.partition: tp.offset for tp in consumer.committed([TopicPartition(topic, p) for p in parts],
                                                                      timeout=10)}
    result = {}
    for p in parts:
        low, high = consumer.get_watermark_offsets(TopicPartition(topic, p), timeout=10)
        start = committed[p] if committed[p] >= 0 else low
        result[p] = (low, high, max(start, low))
    return result


def pending(consumer: Consumer, topic: str):
    """Yields the messages not yet replayed by the consumer's group, then stops (the caller closes it)."""
    todo = {p: (start, high) for p, (low, high, start) in positions(consumer, topic).items() if start < high}
    if not todo:
        return
    consumer.assign([TopicPartition(topic, p, start) for p, (start, _) in todo.items()])
    remaining = set(todo)
    while remaining:
        message = consumer.poll(5.0)
        if message is None:
            break
        if message.error():
            if message.error().code() == KafkaError._PARTITION_EOF:
                remaining.discard(message.partition())
                continue
            raise KafkaException(message.error())
        if message.offset() >= todo[message.partition()][1]:
            remaining.discard(message.partition())
            continue
        yield message


def headers_of(message) -> dict:
    return {k: (v.decode("utf-8", "replace") if v is not None else None) for k, v in (message.headers() or [])}


def summary(message) -> str:
    value = message.value() or b""
    try:
        envelope = json.loads(value)
        event = f"{envelope.get('eventType')} {envelope.get('eventId')}"
    except (ValueError, AttributeError):
        event = f"(not JSON) {value[:60]!r}"
    headers = headers_of(message)
    reason = next((headers[h] for h in REASON_HEADERS if headers.get(h)), "?")
    reason = reason.split("threw exception; ", 1)[-1]     # Spring wraps the cause in the listener's name
    key = (message.key() or b"").decode("utf-8", "replace")
    return f"  p{message.partition()}@{message.offset()}  key={key}  {event}\n      reason: {reason[:300]}"


def cmd_list(_args) -> int:
    topics = dead_letter_topics()
    consumer = new_consumer(REPLAY_GROUP)
    print(f"{'dead-letter topic':62} {'total':>6} {'replayed':>8} {'pending':>7}")
    waiting = 0
    for topic in topics:
        total = replayed = 0
        for low, high, start in positions(consumer, topic).values():
            total += high - low
            replayed += start - low
        waiting += total - replayed
        print(f"{topic:62} {total:6} {replayed:8} {total - replayed:7}")
    consumer.close()
    print(f"\n{waiting} message(s) pending." + ("  See them: python3 scripts/dlt.py show TOPIC" if waiting else ""))
    return 0


def cmd_show(args) -> int:
    shown = 0
    consumer = new_consumer(REPLAY_GROUP)         # reads the replay position, never commits it
    for message in pending(consumer, args.topic):
        if shown >= args.limit:
            print(f"  ... more (use --limit)")
            break
        print(summary(message))
        if args.full:
            # notification.commands carry one-time links: --full prints secrets, do not share the output.
            print("      value: " + (message.value() or b"").decode("utf-8", "replace"))
        shown += 1
    consumer.close()
    print(f"{shown} pending message(s) shown from {args.topic}")
    return 0


def cmd_replay(args) -> int:
    target = original_topic(args.topic)
    producer = Producer({"bootstrap.servers": BOOTSTRAP, "enable.idempotence": True})
    consumer = new_consumer(REPLAY_GROUP)
    last = {}
    count = 0
    for message in pending(consumer, args.topic):
        print(summary(message))
        if not args.dry_run:
            headers = [(k, v) for k, v in (message.headers() or []) if not k.startswith(DLT_HEADER_PREFIXES)]
            headers.append(("dlt-replayed-from", f"{args.topic}:{message.partition()}@{message.offset()}".encode()))
            producer.produce(target, key=message.key(), value=message.value(), headers=headers)
            last[message.partition()] = message.offset()
        count += 1
        if not args.dry_run and count % 500 == 0:
            commit(producer, consumer, args.topic, last)
    if not args.dry_run and last:
        commit(producer, consumer, args.topic, last)
    consumer.close()
    verb = "would be replayed" if args.dry_run else f"replayed to {target}"
    print(f"{count} message(s) {verb}.")
    return 0


def commit(producer, consumer, topic, last) -> None:
    """Commit the replay position only once the messages are safely re-published."""
    if producer.flush(30) != 0:
        sys.exit("Some messages could not be re-published; the replay position was not moved. Try again.")
    consumer.commit(offsets=[TopicPartition(topic, p, o + 1) for p, o in last.items()], asynchronous=False)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command")
    show = sub.add_parser("show", help="pending messages of a dead-letter topic")
    show.add_argument("topic")
    show.add_argument("--limit", type=int, default=20)
    show.add_argument("--full", action="store_true", help="print the whole value (may contain secrets)")
    replay = sub.add_parser("replay", help="re-publish pending messages to the original topic")
    replay.add_argument("topic")
    replay.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    for name in ("topic",):
        if getattr(args, name, None) and not args.topic.endswith(".dlt"):
            sys.exit("Give a dead-letter topic (name ending in .dlt); list them with: python3 scripts/dlt.py")
    return {"show": cmd_show, "replay": cmd_replay}.get(args.command, cmd_list)(args)


if __name__ == "__main__":
    sys.exit(main())
