# ---- Steg 1: bygg applikationen med Maven ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Hämta beroenden först så att de cachas mellan byggen
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true

COPY src ./src
RUN mvn -B -q package -DskipTests

# ---- Steg 2: kör applikationen ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN useradd --system --create-home smartsearch \
    && mkdir -p /app/uploads \
    && chown -R smartsearch:smartsearch /app

COPY --from=build --chown=smartsearch:smartsearch /build/target/*.war /app/app.war

USER smartsearch
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.war"]
