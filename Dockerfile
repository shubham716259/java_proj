# Multi-stage Docker build: React (Vite) Frontend + Core Java 17 REST API
FROM node:20-alpine AS frontend-build
WORKDIR /frontend
COPY smart-notes/frontend/package.json smart-notes/frontend/package-lock.json ./
RUN npm ci
COPY smart-notes/frontend/index.html smart-notes/frontend/vite.config.js ./
COPY smart-notes/frontend/public/ ./public/
COPY smart-notes/frontend/src/ ./src/
RUN npm run build

FROM eclipse-temurin:17-jdk-alpine AS backend-build
WORKDIR /backend
COPY smart-notes/backend/lib/ ./lib/
COPY smart-notes/backend/src/ ./src/
RUN mkdir -p bin && \
    javac -encoding UTF-8 -cp "lib/mysql-connector-j.jar:lib/gson.jar:src" -d bin \
    src/model/*.java \
    src/util/*.java \
    src/dao/*.java \
    src/service/*.java \
    src/handler/*.java \
    src/Main.java

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

COPY --from=backend-build /backend/bin ./bin
COPY --from=backend-build /backend/lib ./lib
COPY smart-notes/backend/migrations/ ./migrations/
COPY --from=frontend-build /frontend/dist ./frontend-dist

EXPOSE 8080
ENV PORT=8080
ENV FRONTEND_DIST_DIR=/app/frontend-dist
ENV AUTO_MIGRATE=true

CMD ["java", "-cp", "bin:lib/mysql-connector-j.jar:lib/gson.jar", "Main"]
