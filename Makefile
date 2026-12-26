# Shortcuts for the local stack. Run `make help` for the list.
COMPOSE = docker compose
KAFKA   = $(COMPOSE) exec kafka /opt/kafka/bin

.PHONY: help up down reset ps topics generator generator-docker tail-payments tail-labels count test

help:            ## List targets
	@grep -E '^[a-z-]+:.*##' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-17s %s\n", $$1, $$2}'

up:              ## Start Kafka, Postgres (pgvector) and create topics
	$(COMPOSE) up -d --wait kafka postgres
	$(COMPOSE) up kafka-init

down:            ## Stop the stack, keep data
	$(COMPOSE) --profile app --profile llm down

reset:           ## Stop the stack and delete all data volumes
	$(COMPOSE) --profile app --profile llm down -v

ps:              ## Show container health
	$(COMPOSE) ps

topics:          ## List Kafka topics
	$(KAFKA)/kafka-topics.sh --bootstrap-server localhost:29092 --list

generator:       ## Run the event generator on your laptop (needs `make up` first)
	./mvnw -q -pl event-generator -am spring-boot:run

generator-docker: ## Run the event generator as a container
	$(COMPOSE) --profile app up -d --build event-generator

tail-payments:   ## Watch payment events
	$(KAFKA)/kafka-console-consumer.sh --bootstrap-server localhost:29092 --topic payments.raw --property print.key=true

tail-labels:     ## Watch ground-truth labels (for checking the generator, not for the decision path)
	$(KAFKA)/kafka-console-consumer.sh --bootstrap-server localhost:29092 --topic payments.labels

count:           ## Messages per topic so far (run twice, 60 s apart, to check about 5 a second)
	$(KAFKA)/kafka-get-offsets.sh --bootstrap-server localhost:29092 --topic payments.raw | awk -F: '{s+=$$3} END {print "payments.raw:", s}'

test:            ## Build and run all tests (no Docker needed)
	./mvnw -q verify
