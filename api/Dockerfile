# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/stocksense.jar extract --destination /app

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build /app ./

# Render's free plan gives 512 MB and a slice of one CPU, so the JVM is sized for that:
# a capped heap, the single-threaded collector, C1-only JIT for fast warm-up, small thread stacks.
ENV JVM_FLAGS="-Xmx300m -Xss512k -XX:+UseSerialGC -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m \
-XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError"

# Class Data Sharing: a training run that stops once the context has started records the loaded
# classes, and every later start maps them instead of parsing them again. It needs no database:
# Flyway is off and Hibernate is told not to read JDBC metadata.
RUN java $JVM_FLAGS -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh \
      -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
      -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
      -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
      -Dspring.datasource.hikari.initialization-fail-timeout=-1 -Dspring.datasource.hikari.minimum-idle=0 \
      -Dapp.jwt.secret=cds-training-run-only-not-a-real-secret -Dapp.demo.seed=false \
      -jar stocksense.jar \
 && chown app:app app.jsa

USER app
ENV JAVA_TOOL_OPTIONS="$JVM_FLAGS -XX:SharedArchiveFile=app.jsa -Xshare:auto"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "stocksense.jar"]
