#!/bin/sh
# Creates every topic in topics.txt and its .dlq twin (ADR-008 §6). Safe to run again: --if-not-exists.
# Runs in the one-shot kafka-init container; KAFKA_TOPIC_PARTITIONS is 1 in dev, 3 on servers.
set -eu
BOOT="${KAFKA_BOOTSTRAP:-kafka:19092}"
PARTS="${KAFKA_TOPIC_PARTITIONS:-1}"
RETENTION_MS=604800000   # 7 days
grep -v '^[[:space:]]*#' /topics.txt | grep -v '^[[:space:]]*$' | while read -r t; do
  for name in "$t" "$t.dlq"; do
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOT" --create --if-not-exists \
      --topic "$name" --partitions "$PARTS" --replication-factor 1 --config retention.ms="$RETENTION_MS" >/dev/null
    echo "topic ready: $name"
  done
done
