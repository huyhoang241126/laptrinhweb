#!/usr/bin/env bash
set -euo pipefail

BOOTSTRAP="${KAFKA_BOOTSTRAP:-kafka:9092}"
KAFKA_TOPICS="/opt/kafka/bin/kafka-topics.sh"

TOPICS=(
  "order.events"
  "payment.events"
  "inventory.events"
  "table.events"
  "menu.events"
  "user.events"
  "review.events"
  "campaign.events"
  "hr.events"
  "audit.events"
)

echo "Creating Kafka topics on ${BOOTSTRAP}..."

for topic in "${TOPICS[@]}"; do
  "${KAFKA_TOPICS}" --bootstrap-server "${BOOTSTRAP}" \
    --create --if-not-exists \
    --topic "${topic}" \
    --partitions 3 \
    --replication-factor 1 \
    --config retention.ms=604800000

  "${KAFKA_TOPICS}" --bootstrap-server "${BOOTSTRAP}" \
    --create --if-not-exists \
    --topic "${topic}.DLT" \
    --partitions 1 \
    --replication-factor 1 \
    --config retention.ms=1209600000
done

echo "All Kafka topics created:"
"${KAFKA_TOPICS}" --bootstrap-server "${BOOTSTRAP}" --list | sort

