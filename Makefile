# TheragenX ops — thin delegating layer; all logic lives in ops/*.sh (KISS).
# Usage: `make` or `make help` lists targets. Restore: `make restore FILE=backups/x.json`

.DEFAULT_GOAL := help
.PHONY: help build start stop test logs clean backup restore

help: ## Show this help
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  \033[36m%-10s\033[0m %s\n", $$1, $$2}'

build: ## Build the backend Docker image
	./ops/run.sh build

start: ## Start the stack (docker compose up)
	./ops/run.sh start

stop: ## Stop the stack
	./ops/run.sh stop

test: ## Run the backend test suite
	./ops/run.sh test

logs: ## Tail service logs
	./ops/run.sh logs

clean: ## Remove containers, images and build artifacts
	./ops/run.sh clean

backup: ## Snapshot all cases to a timestamped backup file
	./ops/backup.sh

restore: ## Restore cases from a backup: make restore FILE=backups/x.json
	@if [ -z "$(FILE)" ]; then echo "ERROR: FILE is required — usage: make restore FILE=backups/x.json" >&2; exit 1; fi
	./ops/restore.sh "$(FILE)"
