# smoke-tests

REST Assured smoke tests that run against the Docker Compose stack. Today there is one test, `HealthSmokeTest`, which checks `/actuator/health` on authz-service. Story 6.3 adds the end-to-end flows, and Story 1.7 adds the Playwright sign-in test.

The module is built only with the `smoke` Maven profile, so a plain `./mvnw verify` never needs a running stack:

```bash
SMOKE_BASE_URL=http://127.0.0.1:18081 ./mvnw -B -Psmoke -pl smoke-tests verify
```
