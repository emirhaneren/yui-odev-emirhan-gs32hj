
# 1. Build aşaması
FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B clean package -DskipTests

# 2. Çalıştırma aşaması
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/ /tmp/target/

RUN JAR_FILE="$(find /tmp/target -maxdepth 1 -type f -name '*.jar' ! -name 'original-*' | head -n 1)" \
    && test -n "$JAR_FILE" \
    && cp "$JAR_FILE" app.jar \
    && rm -rf /tmp/target

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
