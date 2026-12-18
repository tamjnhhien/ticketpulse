# Sourced inside toolchain containers by `make test` / `make security-scan`.
# Lets builds work behind a TLS-inspecting proxy; every step is a no-op without one.
#   /extra-ca.crt : proxy root CA (PEM), mounted from EXTRA_CA_CERT, empty otherwise
#   HTTPS_PROXY   : injected by Docker from ~/.docker/config.json

if [ -s /extra-ca.crt ]; then
  # Go (Trivy, go test) and most CLIs read SSL_CERT_FILE; Node reads NODE_EXTRA_CA_CERTS.
  for bundle in /etc/ssl/certs/ca-certificates.crt /etc/ssl/cert.pem; do
    if [ -f "$bundle" ]; then
      cat "$bundle" /extra-ca.crt > /tmp/ca-bundle.pem
      export SSL_CERT_FILE=/tmp/ca-bundle.pem
      break
    fi
  done
  export NODE_EXTRA_CA_CERTS=/extra-ca.crt
  # Java: a private copy of cacerts, so the container can run as a non-root user.
  if command -v keytool >/dev/null 2>&1; then
    cp "$JAVA_HOME/lib/security/cacerts" /tmp/cacerts && chmod u+w /tmp/cacerts
    keytool -importcert -noprompt -keystore /tmp/cacerts -storepass changeit -alias extra-ca \
      -file /extra-ca.crt >/dev/null 2>&1
    export MAVEN_OPTS="${MAVEN_OPTS:-} -Djavax.net.ssl.trustStore=/tmp/cacerts -Djavax.net.ssl.trustStorePassword=changeit"
  fi
fi

# Maven ignores HTTPS_PROXY; translate it into a settings file (MAVEN_ARGS is read by Maven 3.9+).
proxy="${HTTPS_PROXY:-${https_proxy:-}}"
if [ -n "$proxy" ] && command -v mvn >/dev/null 2>&1; then
  hp="${proxy#*://}"; hp="${hp%%/*}"; hp="${hp##*@}"
  printf '<settings><proxies><proxy><id>https</id><active>true</active><protocol>https</protocol><host>%s</host><port>%s</port></proxy></proxies></settings>' \
    "${hp%:*}" "${hp##*:}" > /tmp/maven-settings.xml
  export MAVEN_ARGS="-s /tmp/maven-settings.xml"
fi
