# Developing Denny's

## Set up the local environment

**Prerequisites:** JDK 21, Docker with Compose, and `libargon2`.

From the repository root, start PostgreSQL and apply the migrations:

```sh
./local-dev/setup.sh
```

Setup runs Flyway in Docker. It loads the [sample league](fixtures/V027_1__league.sql) once.
If PostgreSQL is running, use `./local-dev/migrate.sh` to apply new migrations.

## Run the server natively

```sh
./local-dev/do-dennys.sh
```

The launcher passes [dennys.config](configs/dennys.config) to Gradle.
To use another properties file, run `./gradlew run -PconfigFile=path/to/file`.
Exported variables override file values. Without `-PconfigFile`, Gradle uses only the environment.
If PostgreSQL uses a port other than `5432`, set `DATABASE_URL` before starting the server.

To change the initial credentials, set `ADMIN_USERNAME` and `ADMIN_PASSWORD` before the first start.
For an existing account, use `POST /auth/password`.

### Debug the server

```sh
./local-dev/do-dennys.sh --debug-jvm
```

Connect a remote JVM debugger to `localhost:5005`. The server waits for the debugger before startup.

### Use the Riot API

Local sign-in and sample data require no Riot API key.
For remote requests, export `RIOT_API_KEY` and `RIOT_PROVIDER_ID`.

By default, the server uses Riot's remote tournament stub endpoints.
To use the live tournament API and enable match polling, run:

```sh
RIOT_USE_STUBS=false ./local-dev/do-dennys.sh
```

Both modes use Riot's regular account and match APIs. The sample IDs are not valid Riot IDs.

## Manage PostgreSQL

```sh
./local-dev/compose.sh logs db
./local-dev/compose.sh exec db psql -U postgres -d postgres
./local-dev/setup.sh down    # Stop the containers and keep the data
```

To **delete the local database** and reload the sample data, stop the server and run `./local-dev/setup.sh reset`.

Flyway stores local history in `public.flyway_schema_history` because `V001` drops the `dennys` schema.
If an older volume has no history in `public`, back up your data before you reset it.

### Add a migration

Add `V0NN__short_description.sql` to [src/migrations/sql](../src/migrations/sql).
Use the next version number. Do not edit an applied migration.

```sh
./local-dev/migrate.sh
./local-dev/do-dennys.sh
```

## Build and test

```sh
./gradlew test          # Unit tests
./gradlew itest         # Integration tests
./gradlew installDist   # Distribution: build/install/dennys/
```

Gradle generates jOOQ sources from the migrations in a temporary PostgreSQL container.
Docker is necessary for the first build, after `clean`, and when the migrations or generator change.
To force regeneration, run `./gradlew generateJooq --rerun-tasks`.
Resetting the local database does not fix generation errors.

Optional: `./scripts/install-hooks.sh` installs a pre-commit hook that runs `ktlintCheck` on the entire project.

### Run the server in Docker

Compose uses the local `dennys:dev` image. Run `build.sh` again after code changes.

```sh
./local-dev/setup.sh
./local-dev/build.sh
./local-dev/compose.sh up dennys
```

To serve a frontend at `/`, set `FRONTEND_PATH` to the built frontend directory before you start the container.
Without a frontend, `/` redirects to Swagger UI.
