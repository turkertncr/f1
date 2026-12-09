FROM eclipse-temurin:17-jdk AS builder
WORKDIR /build

# Cache Maven deps before copying source
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -q

# lombok.config makes Lombok copy @Qualifier onto generated constructors;
# without it the two RestClient beans are ambiguous at startup.
COPY lombok.config ./
COPY src/ src/
RUN ./mvnw clean package -DskipTests -q

# ── Stage 2: Run ────────────────────────────────────────────────
FROM eclipse-temurin:17-jre
WORKDIR /app

COPY --from=builder /build/target/f1-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]