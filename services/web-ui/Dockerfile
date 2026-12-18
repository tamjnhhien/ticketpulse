# syntax=docker/dockerfile:1.7

FROM node:24-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
# Behind a TLS-inspecting proxy: trust its root CA (PEM, build secret "extra_ca") for npm.
# npm reads HTTPS_PROXY itself. No-op when the secret is empty.
RUN --mount=type=secret,id=extra_ca,required=false --mount=type=cache,target=/root/.npm \
    if [ -s /run/secrets/extra_ca ]; then export NODE_EXTRA_CA_CERTS=/run/secrets/extra_ca; fi; \
    npm ci --no-audit --no-fund

COPY . .
RUN npm run build

FROM nginx:1.30-alpine
# Run as the image's nginx user: drop the root-only `user` directive, move the pid file to /tmp
# and hand it the temp/cache dir. Two workers are plenty for static files + proxying in 64m.
RUN sed -i -e '/^user /d' -e 's/^worker_processes.*/worker_processes 2;/' \
      -e 's|^pid .*|pid /tmp/nginx.pid;|' /etc/nginx/nginx.conf \
 && chown -R nginx:nginx /var/cache/nginx
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
USER nginx

EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -Y off -qO- http://127.0.0.1:8080/healthz >/dev/null || exit 1
