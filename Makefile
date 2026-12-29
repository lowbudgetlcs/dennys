# Config
APP_NAME = dennys
TAG = local
CONTAINER_NAME = $(APP_NAME)-container
FRONTEND_PATH ?= $(shell [ -e ./frontend ] && realpath ./frontend || echo ./frontend)
export FRONTEND_PATH

.PHONY: all clean stop build debug-build run db swagger refresh jooq test dev seed hook format check

# Build and run by default
all: build run

dev: build
	docker compose up --attach dennys

# Clean up the Docker image
clean: stop
	docker rmi $(APP_NAME):$(TAG) || true

# Stop the Docker container
stop:
	docker compose down

# Build the application
build:
	docker build -t $(APP_NAME):$(TAG) --target local -f ./docker/Dockerfile .

# Build without caching and readable output
debug-build:
	docker build --no-cache --progress=plain -t $(APP_NAME):$(TAG) --target local -f ./docker/Dockerfile .

# Run all containers
run: 
	docker compose up dennys db --attach dennys

seed:
	./scripts/seed_local.sh

drop:
	docker volume rm dennys-data

# Start database
db:
	docker compose up db 

swag:
	docker compose up swagger-editor

# A full refresh. WARNING: Deletes all data stored in the postgres data volume
refresh: clean drop build run

# Generate new JOOQ data classes from sql migrations
jooq:
	./gradlew generateJooq 

# Run tests
test:
	./gradlew test itest

# Run to install pre-commit hooks (Recommended to do first)
hook:
	./gradlew installGitHooks

# Manual format (this is done automatically by the pre-commit hook if installed)
format:
	./gradlew ktlintFormat

# Checks lints from detekt and ktlint (we should be doing this passively to fix lints)
check:
	./gradlew ktlintCheck detekt
