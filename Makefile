.PHONY: setup build start stop restart ps logs test check-ports clean nuke-data migrate backup restore

ifneq (,$(wildcard .env))
include .env
export
endif

COMPOSE_FILE := deploy/compose/compose.yaml
COMPOSE := docker compose -f $(COMPOSE_FILE)
COMMON_RELEASE_VERSION := $(shell sed -n 's:.*<finance-common\.release\.version>\(.*\)</finance-common\.release\.version>.*:\1:p' build/pfos-parent/pom.xml | head -n1 | tr -d '[:space:]')

ifndef JAVA_HOME
DETECTED_JAVA_25 := $(shell /usr/libexec/java_home -v 25 2>/dev/null)
ifneq ($(DETECTED_JAVA_25),)
export JAVA_HOME := $(DETECTED_JAVA_25)
endif
endif

setup:
	./tools/setup.sh

build:
	./tools/install-common.sh $(COMMON_RELEASE_VERSION)
	./mvnw -B package -DskipTests
	@if [ -x ./tools/docker/build-images.sh ]; then ./tools/docker/build-images.sh "$(or $(PFOS_VERSION),0.1.0-dev)"; else echo "No service Dockerfiles to build yet (TASK-PLAT-002.1/AUTH-001)."; fi

start:
	$(COMPOSE) up -d --wait

stop:
	$(COMPOSE) stop

restart:
	$(COMPOSE) restart

ps:
	$(COMPOSE) ps -a

logs:
	@if command -v jq >/dev/null 2>&1; then \
		$(COMPOSE) logs -f --no-log-prefix $(SVC) | while IFS= read -r line; do \
			case "$$line" in \{*\}) printf '%s\n' "$$line" | jq . 2>/dev/null || printf '%s\n' "$$line" ;; *) printf '%s\n' "$$line" ;; esac; \
		done; \
	else \
		$(COMPOSE) logs -f $(SVC); \
	fi

test:
	./tools/install-common.sh $(COMMON_RELEASE_VERSION)
	./mvnw -B verify

check-ports:
	./tools/check-ports.sh

clean:
	./mvnw -B clean
	$(COMPOSE) --profile '*' rm -sf
	docker image prune -f >/dev/null 2>&1 || true
	@echo "Cleaned build artifacts and stopped containers (volumes and deploy/secrets preserved)."

nuke-data:
	@if [ "$(I_UNDERSTAND)" != "delete-all-financial-data" ]; then \
		echo "Refusing to delete volumes. Re-run with: make nuke-data I_UNDERSTAND=delete-all-financial-data" >&2; \
		exit 1; \
	fi
	@echo "Tip: once S6 backup is available, take a backup before wiping local data."
	$(COMPOSE) --profile '*' down -v

migrate:
	@echo "Service Flyway migrations available from TASK-AUTH-001 (platform migrations run via db-init on start)." >&2
	@exit 1

backup:
	@echo "Backup command available from S6 (TASK-OPS-001)." >&2
	@exit 1

restore:
	@echo "Restore command available from S6 (TASK-OPS-001)." >&2
	@exit 1
