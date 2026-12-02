FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY UI/fn-streamer/pom.xml .
COPY UI/fn-streamer/.mvn .mvn
COPY UI/fn-streamer/mvnw .
COPY UI/fn-streamer/src src
RUN ./mvnw -B package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends nginx openssl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
RUN mkdir -p /app/conf
COPY --from=build /build/target/*.jar /app/fn-streamer.jar
COPY fn-streamer/nginx.conf /etc/nginx/conf.d/default.conf
RUN rm -f /etc/nginx/sites-enabled/default
COPY fn-streamer/entrypoint.sh /entrypoint.sh
RUN chmod +x /entrypoint.sh

EXPOSE 443
ENTRYPOINT ["/entrypoint.sh"]
