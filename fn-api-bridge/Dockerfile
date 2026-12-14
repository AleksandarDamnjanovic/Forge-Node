FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY UI/fn-api-bridge/pom.xml .
COPY UI/fn-api-bridge/.mvn .mvn
COPY UI/fn-api-bridge/mvnw .
COPY UI/fn-api-bridge/src src
RUN ./mvnw -B package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends nginx openssl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
RUN mkdir -p /app/conf
COPY --from=build /build/target/*.jar /app/fn-api-bridge.jar
COPY fn-api-bridge/nginx.conf /etc/nginx/conf.d/default.conf
RUN rm -f /etc/nginx/sites-enabled/default
COPY fn-api-bridge/entrypoint.sh /entrypoint.sh
RUN chmod +x /entrypoint.sh

EXPOSE 443
ENTRYPOINT ["/entrypoint.sh"]
