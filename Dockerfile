FROM node:26-alpine AS web-build
WORKDIR /workspace/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS api-build
WORKDIR /workspace
COPY backend/ backend/
COPY --from=web-build /workspace/frontend/dist/captura/browser frontend/dist/captura/browser
RUN mvn -f backend/pom.xml -Pbundled-web -DskipTests package

FROM eclipse-temurin:21-jre
RUN groupadd --system captura && useradd --system --gid captura captura && mkdir -p /data && chown captura:captura /data
WORKDIR /app
COPY --from=api-build /workspace/backend/target/captura-api-0.1.0.jar app.jar
USER captura
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
