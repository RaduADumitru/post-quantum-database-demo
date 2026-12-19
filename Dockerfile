# --- build: compile the app into a single runnable jar ---
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# --- runtime: JDK 27 is the first Java release whose JSSE supports hybrid ML-KEM
#     TLS 1.3 key exchange (JEP 527: X25519MLKEM768, SecP256r1MLKEM768, SecP384r1MLKEM1024) ---
FROM eclipse-temurin:27-jre
WORKDIR /app
COPY --from=build /src/target/pq-db-demo.jar app.jar
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
