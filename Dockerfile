
# ---- Steg 1: dependencies – hämta Maven-beroenden (cachas tills pom.xml ändras) ----
FROM maven:3.9-eclipse-temurin-25-noble AS dependencies
WORKDIR /build
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q dependency:go-offline

# ---- Steg 2: build – kompilera källkoden och bygg WAR-filen ----
FROM dependencies AS build
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests

# ---- Steg 3: extract – dela upp WAR-filen i Spring Boots lager ----
FROM eclipse-temurin:25-jre AS extract
WORKDIR /extract
COPY --from=build /build/target/*.war app.war
RUN java -Djarmode=tools -jar app.war extract --layers --launcher --destination layers

# ---- Steg 4: runtime – den färdiga imagen, ett Docker-lager per Spring Boot-lager ----
FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app

# Systempaket och användare ändras sällan, så de ligger före applagren och återanvänds från cachen
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home smartsearch \
    && mkdir -p /app/uploads \
    && chown smartsearch:smartsearch /app/uploads

# Från minst till mest ändrat: lager som ändras sällan hamnar först och återanvänds från cachen
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./

USER smartsearch
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.WarLauncher"]