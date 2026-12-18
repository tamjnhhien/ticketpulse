# syntax=docker/dockerfile:1.7

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# Behind a TLS-inspecting proxy: trust its root CA (PEM, passed as build secret "extra_ca")
# and point Maven at HTTPS_PROXY, which Maven ignores on its own. Both are no-ops otherwise.
RUN --mount=type=secret,id=extra_ca,required=false \
    if [ -s /run/secrets/extra_ca ]; then \
      keytool -importcert -noprompt -cacerts -storepass changeit -alias extra-ca -file /run/secrets/extra_ca; \
    fi; \
    proxy="${HTTPS_PROXY:-$https_proxy}"; \
    if [ -n "$proxy" ]; then \
      hp="${proxy#*://}"; hp="${hp%%/*}"; hp="${hp##*@}"; \
      printf '<settings><proxies><proxy><id>https</id><active>true</active><protocol>https</protocol><host>%s</host><port>%s</port></proxy></proxies></settings>' \
        "${hp%:*}" "${hp##*:}" > /workspace/settings.xml; \
    else \
      echo '<settings/>' > /workspace/settings.xml; \
    fi

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -s settings.xml dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -s settings.xml -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build --chown=app:app /workspace/target/order-service.jar app.jar
USER app

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"
EXPOSE 8080
# -Y off: bypass any proxy injected into the container env for this local probe.
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -Y off -qO- http://127.0.0.1:8080/actuator/health | grep -q '"status":"UP"' || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
