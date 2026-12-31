FROM eclipse-temurin:21-jre-alpine AS deploy
WORKDIR /app
RUN apk upgrade --no-cache && apk add argon2-dev
ARG DIST_PATH=build/install/dennys
COPY --chmod=755 ${DIST_PATH}/ ./
ENTRYPOINT ["./bin/dennys"]
