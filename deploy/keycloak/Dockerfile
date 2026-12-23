# Build context is deploy/keycloak/: docker build deploy/keycloak
# Keycloak with the authservice realm and the Warm Sunset login theme inside, for environments that cannot mount files
# (ECS Fargate). Compose keeps using the stock image with these files mounted; this image is for deployments.
# The realm file holds ${PLACEHOLDERS} that Keycloak fills from the container environment on the first start into an empty
# database (ADMIN_UI_URL, ADMIN_UI_DEV_URL, AUTH_SERVICE_API_ENABLED, AUTHZ_SERVICE_CLIENT_SECRET, PLATFORM_ADMIN_PASSWORD).
# The build stage runs on the builder's own platform: the result of the build is Java code, the same for every CPU.
FROM --platform=$BUILDPLATFORM quay.io/keycloak/keycloak:26.8.2 AS build
# Build-time options: they must be the same when the container starts, or Keycloak rebuilds on start.
ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true
COPY themes/warm-sunset /opt/keycloak/themes/warm-sunset
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.2
# Links the published package to the repository, so the release workflow's GITHUB_TOKEN may push it.
LABEL org.opencontainers.image.source="https://github.com/YolandaKok/auth-service"
COPY --from=build /opt/keycloak/ /opt/keycloak/
COPY authservice-realm.json /opt/keycloak/data/import/authservice-realm.json
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
