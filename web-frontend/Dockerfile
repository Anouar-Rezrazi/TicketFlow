# Build stage: install exact dependencies from the lock file and build for production.
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# Runtime stage: unprivileged nginx (runs as a non-root user, listens on 8080).
FROM nginxinc/nginx-unprivileged:1.29-alpine
# The official image renders templates with envsubst at start-up: only API_GATEWAY_URL is substituted.
ENV API_GATEWAY_URL=http://api-gateway:8080 \
    NGINX_ENVSUBST_FILTER=^API_GATEWAY_URL$
COPY nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist/web-frontend/browser /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --retries=5 CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1
