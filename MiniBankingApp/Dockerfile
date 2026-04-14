# ═══════════════════════════════════════════════════════════════════
# STAGE 1 — Builder
# ═══════════════════════════════════════════════════════════════════
# We use the official Maven image which has both Java and Maven
# pre-installed. This stage compiles the code and produces a fat JAR.
# This stage is ONLY used during build — it won't be in the final image.
FROM maven:3.9-eclipse-temurin-17 AS builder

# Set working directory inside the container
WORKDIR /app

# Copy pom.xml first and download dependencies separately.
# WHY? Docker caches each line as a layer. If we copy source code
# and pom.xml together, any code change re-downloads all dependencies.
# By separating them, dependency downloads are cached unless pom.xml changes.
COPY pom.xml .
RUN mvn dependency:go-offline -q

# Now copy the source code and build the fat JAR
COPY src ./src
RUN mvn clean package -q -DskipTests
# Output: target/mini-banking-app-1.0.0-jar-with-dependencies.jar


# ═══════════════════════════════════════════════════════════════════
# STAGE 2 — Runtime
# ═══════════════════════════════════════════════════════════════════
# We use a minimal JRE image — no Maven, no compiler, no source code.
# eclipse-temurin:17-jre-jammy is Ubuntu-based with ARM64 support
# (needed for Apple Silicon Macs)
FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

# Copy ONLY the compiled JAR from the builder stage
# This keeps the final image small (~200MB vs ~600MB with Maven)
COPY --from=builder /app/target/mini-banking-app-1.0.0-jar-with-dependencies.jar app.jar

# Create a non-root user for security
# Running as root inside a container is a security risk
RUN addgroup --system banking && adduser --system banking --ingroup banking
USER banking

# Document that the app listens on port 8080
# This doesn't actually expose the port — that's done in K8s or docker run
EXPOSE 8080

# Command to run when the container starts
ENTRYPOINT ["java", "-jar", "app.jar"]