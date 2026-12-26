#!/bin/bash
# Creates the capstone's Kafka topics. Safe to run again: --if-not-exists.
set -euo pipefail
BIN=/opt/kafka/bin
B="${BOOTSTRAP:-kafka:29092}"

create() {
  local topic=$1 partitions=$2; shift 2
  "$BIN/kafka-topics.sh" --bootstrap-server "$B" --create --if-not-exists \
    --topic "$topic" --partitions "$partitions" --replication-factor 1 "$@"
}

# Week 1
create payments.raw     6 --config retention.ms=604800000   # payment events, keyed by accountId
create payments.labels  6 --config retention.ms=604800000   # ground truth, keyed by txnId. Never read by the decision path.

# Later weeks (uncomment when you reach them)
# create fraud.decisions  6     # week 2: typed verdicts
# create payments.dlt     6     # week 6: dead-letter topic

"$BIN/kafka-topics.sh" --bootstrap-server "$B" --list
