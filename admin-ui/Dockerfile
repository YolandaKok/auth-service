# Build context is admin-ui/: docker build admin-ui
# The image holds no environment-specific value: the Keycloak URL, realm and client id are read from the container
# environment at start (docker/40-write-config.sh writes them to config.js), so one image runs in every environment.
# The build stage runs on the builder's own platform (the built files are static and the same for every CPU); only the
# nginx stage below is per target platform.
FROM --platform=$BUILDPLATFORM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
# Reproducible install from the lockfile; lifecycle scripts of dependencies never run.
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:stable-alpine
# Links the published package to the repository, so the release workflow's GITHUB_TOKEN may push it.
LABEL org.opencontainers.image.source="https://github.com/YolandaKok/auth-service"
COPY nginx.conf /etc/nginx/conf.d/default.conf
# The nginx user (101) overwrites config.js at start, so it owns the built files; it never runs as root.
COPY --from=build --chown=101:101 /app/dist /usr/share/nginx/html
COPY --chmod=755 docker/40-write-config.sh /docker-entrypoint.d/40-write-config.sh
EXPOSE 8080
