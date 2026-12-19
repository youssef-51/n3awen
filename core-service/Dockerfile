# Contexte de build : ce dossier (le service se construit seul)
#   docker build -t n3awen-core core-service

# --- Étape 1 : compilation ---
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
# Le pom d'abord, pour profiter du cache Docker des dépendances
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true
COPY src src
RUN mvn -B -q package -DskipTests

# --- Étape 2 : exécution ---
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app \
 && mkdir -p /var/log/n3awen && chown app:app /var/log/n3awen
WORKDIR /app
COPY --from=build /app/target/core-service-*.jar app.jar
USER app
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -qO- http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
