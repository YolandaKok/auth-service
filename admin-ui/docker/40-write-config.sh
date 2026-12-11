#!/bin/sh
# Runs when the admin-ui container starts (nginx's /docker-entrypoint.d): writes the runtime settings of the UI into
# config.js, which index.html loads before the app. Fails with the name of a missing variable.
# CONFIG_FILE is only for the test; the image uses the default.
set -eu

config_file="${CONFIG_FILE:-/usr/share/nginx/html/config.js}"

for name in KEYCLOAK_URL KEYCLOAK_REALM KEYCLOAK_CLIENT_ID; do
  eval "value=\${$name:-}"
  if [ -z "$value" ]; then
    echo "admin-ui: the environment variable $name is not set" >&2
    exit 1
  fi
done

# Escapes a value for a double-quoted JavaScript string.
js_string() {
  printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/</\\u003c/g'
}

# Truncates the existing file (owned by the nginx user) instead of replacing it, so no write access to its directory is needed.
cat > "$config_file" <<EOF
window.__APP_CONFIG__ = {
  keycloakUrl: "$(js_string "$KEYCLOAK_URL")",
  keycloakRealm: "$(js_string "$KEYCLOAK_REALM")",
  keycloakClientId: "$(js_string "$KEYCLOAK_CLIENT_ID")",
};
EOF
echo "admin-ui: wrote $config_file"
