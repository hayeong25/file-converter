# Stage 1: Build
FROM eclipse-temurin:21-jdk AS builder
WORKDIR /app
COPY gradle/ gradle/
COPY gradlew build.gradle settings.gradle ./
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon || true
COPY src/ src/
RUN ./gradlew build -x test --no-daemon

# Stage 2: Runtime
FROM eclipse-temurin:21-jre

RUN apt-get update && \
    apt-get install -y --no-install-recommends \
        libreoffice-core \
        libreoffice-writer \
        libreoffice-calc \
        libreoffice-impress \
        fonts-noto-cjk \
        fontconfig && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar

ENV PORT=8080
ENV JODCONVERTER_LOCAL_OFFICE_HOME=/usr/lib/libreoffice
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java -jar -Xmx256m -Dserver.port=${PORT} -Djodconverter.local.office-home=${JODCONVERTER_LOCAL_OFFICE_HOME} app.jar"]