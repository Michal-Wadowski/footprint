# Runtime image only: the jar is built on the development machine (./mvnw package) and copied in by deploy-minipc.sh,
# so minipc never compiles. Java 25 matches the project's release level.
FROM eclipse-temurin:25-jre

WORKDIR /app
COPY footprint.jar /app/footprint.jar

EXPOSE 8080
# The largest single piece of work is a GPX of ~26k points during an import; 384 MB leaves room for it
ENTRYPOINT ["java", "-Xmx384m", "-XX:+UseSerialGC", "-jar", "/app/footprint.jar"]
