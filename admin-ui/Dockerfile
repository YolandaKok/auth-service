# Build context is admin-ui/: docker build --build-arg VITE_KEYCLOAK_URL=... admin-ui
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
# Reproducible install from the lockfile; lifecycle scripts of dependencies never run.
RUN npm ci --ignore-scripts
COPY . .
ARG VITE_KEYCLOAK_URL
ARG VITE_KEYCLOAK_REALM
ARG VITE_KEYCLOAK_CLIENT_ID
RUN npm run build

FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
