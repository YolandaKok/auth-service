#!/usr/bin/env bash
# Story 1.1 prototype: checks the Keycloak Organizations assumptions behind AD-1 and AD-8.
# Prints one RESULT line per check (PASS, FAIL or INCONCLUSIVE) with evidence.
# FAIL = a demonstrated missing capability. INCONCLUSIVE = setup or infrastructure error.
# Exit code is non-zero if any check is INCONCLUSIVE or did not run.
set -u

KC="${KC_URL:-http://localhost:18080}"
MAIL="${MAILPIT_URL:-http://localhost:18025}"
REALM=authproto
CLIENT=proto-client
REDIRECT="http://localhost:18999/cb"
DIR="$(cd "$(dirname "$0")" && pwd)"
WORK="$DIR/.work"
mkdir -p "$WORK"
trap 'rm -rf "$WORK"' EXIT

S="$(date +%s)$RANDOM"
ALIAS_A="orga$S"; ALIAS_B="orgb$S"
DOM_A="a$S.test"; DOM_B="b$S.test"
IDP="google-a$S"
PW='Passw0rd!'
ADMIN="$KC/admin/realms/$REALM"

ALL_CHECKS="fixture.realm fixture.organizations-enabled fixture.client fixture.mapper claim.direct-grant claim.auth-code claim.organization-id invite.new-user invite.existing-user idp.domain-redirect-a idp.domain-no-redirect-b idp.auto-membership multi.membership"
RESULTS=""
HTTP_CODE=0
ADM_BODY=""

result() { # id status evidence
  printf 'RESULT %-32s %-12s %s\n' "$1" "$2" "$3"
  RESULTS="$RESULTS|$1=$2"
}
status_of() { case "$RESULTS" in *"|$1=PASS"*) echo PASS ;; *"|$1=FAIL"*) echo FAIL ;; *"|$1=INCONCLUSIVE"*) echo INCONCLUSIVE ;; *) echo NONE ;; esac; }
info() { printf 'INFO   %s\n' "$*"; }

admin_token() {
  curl -sS -m 20 -d client_id=admin-cli -d username=admin -d password=admin -d grant_type=password \
    "$KC/realms/master/protocol/openid-connect/token" | jq -r '.access_token // empty'
}
# adm METHOD PATH [json-body]: prints the body, sets HTTP_CODE
adm() {
  local method="$1" path="$2" body="${3:-}" tok out
  tok="$(admin_token)"
  if [ -n "$body" ]; then
    out="$(curl -sS -m 30 -o - -w '\n%{http_code}' -X "$method" -H "Authorization: Bearer $tok" -H 'Content-Type: application/json' -d "$body" "$ADMIN$path")"
  else
    out="$(curl -sS -m 30 -o - -w '\n%{http_code}' -X "$method" -H "Authorization: Bearer $tok" "$ADMIN$path")"
  fi
  HTTP_CODE="${out##*$'\n'}"
  ADM_BODY="${out%$'\n'*}"
  printf '%s' "$ADM_BODY"
}
jwt_payload() {
  local p m
  p="$(printf '%s' "$1" | cut -d. -f2 | tr '_-' '/+')"
  m=$(( ${#p} % 4 ))
  [ "$m" -eq 2 ] && p="$p=="
  [ "$m" -eq 3 ] && p="$p="
  printf '%s' "$p" | base64 -d 2>/dev/null
}
form_action() { tr '\n' ' ' < "$1" | grep -oE '<form [^>]*action="[^"]*"' | head -1 | sed -E 's/.*action="//;s/"$//;s/&amp;/\&/g'; }
location_of() { grep -i '^location:' "$1" | head -1 | sed -E 's/^[Ll]ocation: *//' | tr -d '\r\n'; }

# direct_token USER SCOPE -> access token (empty on failure)
direct_token() {
  curl -sS -m 30 -d client_id=$CLIENT -d "username=$1" -d "password=$PW" -d grant_type=password \
    --data-urlencode "scope=$2" "$KC/realms/$REALM/protocol/openid-connect/token" | jq -r '.access_token // empty'
}
# claim_of TOKEN -> compact JSON of the organization claim (null when absent)
claim_of() { jwt_payload "$1" | jq -c '.organization'; }
# claim_aliases TOKEN -> sorted organization aliases, whatever the claim shape
claim_aliases() { jwt_payload "$1" | jq -c '[.organization // empty | if type=="array" then .[] else keys[] end] | sort'; }

# browser_code USER -> authorization code from a full browser-style login (identity-first, then password)
browser_code() {
  local jar="$WORK/login-$1.jar" page="$WORK/login-$1.html" hdr="$WORK/login-$1.hdr" act loc
  rm -f "$jar"
  curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" \
    "$KC/realms/$REALM/protocol/openid-connect/auth?client_id=$CLIENT&response_type=code&scope=openid%20organization&redirect_uri=$(printf '%s' "$REDIRECT" | sed 's#:#%3A#;s#/#%2F#g')&state=s" || return 1
  act="$(form_action "$page")"; [ -n "$act" ] || return 1
  curl -sS -m 30 -c "$jar" -b "$jar" -D "$hdr" -o "$page" --data-urlencode "username=$1" "$act" || return 1
  if ! grep -qi '^location:.*code=' "$hdr"; then
    act="$(form_action "$page")"; [ -n "$act" ] || return 1
    curl -sS -m 30 -c "$jar" -b "$jar" -D "$hdr" -o "$page" --data-urlencode "password=$PW" -d credentialId= "$act" || return 1
  fi
  loc="$(location_of "$hdr")"
  printf '%s' "$loc" | sed -nE 's/.*[?&]code=([^&]*).*/\1/p'
}
code_token() { # CODE -> access token
  curl -sS -m 30 -d grant_type=authorization_code -d client_id=$CLIENT -d "code=$1" --data-urlencode "redirect_uri=$REDIRECT" \
    "$KC/realms/$REALM/protocol/openid-connect/token" | jq -r '.access_token // empty'
}

# identity_first EMAIL -> sets IF_STATUS, IF_LOCATION, IF_PASSWORD (yes/no), IF_SOCIAL (aliases shown)
identity_first() {
  local jar="$WORK/idf.jar" page="$WORK/idf.html" hdr="$WORK/idf.hdr" act
  rm -f "$jar" "$hdr"
  IF_STATUS=""; IF_LOCATION=""; IF_PASSWORD=no; IF_SOCIAL=""
  curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" \
    "$KC/realms/$REALM/protocol/openid-connect/auth?client_id=$CLIENT&response_type=code&scope=openid%20organization&redirect_uri=$(printf '%s' "$REDIRECT" | sed 's#:#%3A#;s#/#%2F#g')&state=s" || return 1
  act="$(form_action "$page")"; [ -n "$act" ] || return 1
  curl -sS -m 30 -c "$jar" -b "$jar" -D "$hdr" -o "$page" --data-urlencode "username=$1" "$act" || return 1
  IF_STATUS="$(head -1 "$hdr" | tr -d '\r' | awk '{print $2}')"
  IF_LOCATION="$(location_of "$hdr")"
  tr '\n' ' ' < "$page" | grep -q 'id="password"' && IF_PASSWORD=yes
  IF_SOCIAL="$(tr '\n' ' ' < "$page" | grep -oE 'id="social-[^"]*"' | sed -E 's/id="social-//;s/"//' | tr '\n' ',' | sed 's/,$//')"
  return 0
}

# mail_link EMAIL -> first link of this run's message to EMAIL (polls up to 30s)
mail_link() {
  local i id body
  for i in $(seq 1 15); do
    id="$(curl -sS -m 10 "$MAIL/api/v1/search?query=to:%22$1%22" | jq -r '.messages[0].ID // empty')"
    if [ -n "$id" ]; then
      body="$(curl -sS -m 10 "$MAIL/api/v1/message/$id" | jq -r '.Text')"
      printf '%s' "$body" | grep -oE 'http://[^ ]+' | head -1 | tr -d '\r\n'
      return 0
    fi
    sleep 2
  done
  return 1
}

create_user() { # username email -> id (empty on failure)
  local loc
  adm POST /users "{\"username\":\"$1\",\"email\":\"$2\",\"firstName\":\"Test\",\"lastName\":\"User\",\"enabled\":true,\"emailVerified\":true,\"credentials\":[{\"type\":\"password\",\"value\":\"$PW\",\"temporary\":false}]}" >/dev/null
  [ "$HTTP_CODE" = 201 ] || return 1
  adm GET "/users?username=$1&exact=true" | jq -r '.[0].id // empty'
}
create_org() { # alias domain -> id (empty on failure)
  adm POST /organizations "{\"name\":\"Org $1\",\"alias\":\"$1\",\"domains\":[{\"name\":\"$2\"}]}" >/dev/null
  [ "$HTTP_CODE" = 201 ] || return 1
  adm GET "/organizations?search=Org%20$1&exact=true" | jq -r '.[0].id // empty'
}
member_aliases() { adm GET "/organizations/members/$1/organizations" | jq -c '[.[].alias] | sort'; }
set_mapper_org_id() { # true|false
  local scope mapper
  scope="$(adm GET /client-scopes | jq -r '.[]|select(.name=="organization")|.id')"
  mapper="$(adm GET "/client-scopes/$scope/protocol-mappers/models" | jq -c '.[]|select(.protocolMapper=="oidc-organization-membership-mapper")|.config.addOrganizationId=("'"$1"'")')"
  [ -n "$mapper" ] || return 1
  adm PUT "/client-scopes/$scope/protocol-mappers/models/$(printf '%s' "$mapper" | jq -r .id)" "$mapper" >/dev/null
  [ "$HTTP_CODE" = 204 ]
}

# ---------------------------------------------------------------- readiness
info "run suffix $S (fresh fixtures: $ALIAS_A, $ALIAS_B)"
ready=no
for i in $(seq 1 "${READY_TRIES:-60}"); do
  if curl -sf -m 5 "$KC/realms/$REALM/.well-known/openid-configuration" >/dev/null 2>&1; then ready=yes; break; fi
  sleep 3
done
mail_ready=no
for i in $(seq 1 20); do
  if curl -sf -m 5 "$MAIL/api/v1/info" >/dev/null 2>&1; then mail_ready=yes; break; fi
  sleep 2
done
if [ "$ready" != yes ] || [ "$mail_ready" != yes ]; then
  result fixture.realm INCONCLUSIVE "stack not ready (keycloak=$ready mailpit=$mail_ready); run: docker compose -f deploy/prototype/docker-compose.yml up -d"
else
  # The master realm demands HTTPS from non-localhost callers; relax it for the throwaway stack so the Admin API is reachable.
  docker compose -f "$DIR/docker-compose.yml" exec -T keycloak sh -c \
    '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin >/dev/null && /opt/keycloak/bin/kcadm.sh update realms/master -s sslRequired=NONE' >/dev/null 2>&1
  if [ -z "$(admin_token)" ]; then
    result fixture.realm INCONCLUSIVE "no admin token (is the stack from this compose file running?)"
  fi
fi

# ---------------------------------------------------------------- fixture assertions
if [ -n "$(admin_token 2>/dev/null)" ] && [ "$ready" = yes ]; then
  adm GET "" > "$WORK/realm.json"; rcode=$HTTP_CODE
  realm="$(cat "$WORK/realm.json")"
  if [ "$rcode" = 200 ] && [ "$(printf '%s' "$realm" | jq -r .realm)" = "$REALM" ]; then
    result fixture.realm PASS "realm $REALM imported"
  else
    result fixture.realm INCONCLUSIVE "realm $REALM missing (http $rcode)"
  fi
  if [ "$(printf '%s' "$realm" | jq -r .organizationsEnabled)" = true ]; then
    result fixture.organizations-enabled PASS "organizationsEnabled=true"
  else
    result fixture.organizations-enabled INCONCLUSIVE "organizationsEnabled is not true in the imported realm"
  fi
  cl="$(adm GET "/clients?clientId=$CLIENT" | jq -c '.[0] // empty')"
  if [ -n "$cl" ] && [ "$(printf '%s' "$cl" | jq -r '.publicClient and .directAccessGrantsEnabled and .standardFlowEnabled')" = true ] \
     && [ "$(printf '%s' "$cl" | jq -r '[.optionalClientScopes[]?, .defaultClientScopes[]?] | index("organization") != null')" = true ]; then
    result fixture.client PASS "$CLIENT public, direct grant + standard flow on, organization scope attached (optional: $(printf '%s' "$cl" | jq -r '.optionalClientScopes | index("organization") != null'))"
  else
    result fixture.client INCONCLUSIVE "client $CLIENT missing or misconfigured"
  fi
  mp="$(adm GET /client-scopes | jq -c '.[]|select(.name=="organization")|.protocolMappers[]?|select(.protocolMapper=="oidc-organization-membership-mapper")|{name,config}')"
  if [ -n "$mp" ]; then
    result fixture.mapper PASS "organization scope has oidc-organization-membership-mapper: $mp"
  else
    result fixture.mapper INCONCLUSIVE "organization scope or its Organization Membership mapper missing"
  fi
fi

FIXTURE_OK=yes
for c in fixture.realm fixture.organizations-enabled fixture.client fixture.mapper; do
  [ "$(status_of $c)" = PASS ] || FIXTURE_OK=no
done

# ---------------------------------------------------------------- per-run fixtures
SETUP_OK=no
if [ "$FIXTURE_OK" = yes ]; then
  ORG_A="$(create_org "$ALIAS_A" "$DOM_A")"; ORG_B="$(create_org "$ALIAS_B" "$DOM_B")"
  UA="$(create_user "ua$S" "ua$S@$DOM_A")"; UB="$(create_user "ub$S" "ub$S@$DOM_B")"
  if [ -n "$ORG_A" ] && [ -n "$ORG_B" ] && [ -n "$UA" ] && [ -n "$UB" ]; then
    adm POST "/organizations/$ORG_A/members" "\"$UA\"" >/dev/null; c1=$HTTP_CODE
    adm POST "/organizations/$ORG_B/members" "\"$UB\"" >/dev/null; c2=$HTTP_CODE
    if [ "$c1" = 201 ] && [ "$c2" = 201 ]; then SETUP_OK=yes; fi
  fi
  [ "$SETUP_OK" = yes ] || info "per-run fixture setup failed (orgs/users/members); dependent checks will not run"
fi

# ---------------------------------------------------------------- claim checks
if [ "$SETUP_OK" = yes ]; then
  set_mapper_org_id false || info "could not reset addOrganizationId=false"
  ca=""; cb=""
  ta="$(direct_token "ua$S" "openid organization")"; tb="$(direct_token "ub$S" "openid organization")"
  tn="$(direct_token "ua$S" "openid")"
  if [ -z "$ta" ] || [ -z "$tb" ]; then
    result claim.direct-grant INCONCLUSIVE "direct grant returned no token"
  else
    ca="$(claim_of "$ta")"; cb="$(claim_of "$tb")"
    if [ "$ca" = "[\"$ALIAS_A\"]" ] && [ "$cb" = "[\"$ALIAS_B\"]" ] && [ -n "$tn" ] && [ "$(claim_of "$tn")" = null ]; then
      result claim.direct-grant PASS "userA claim=$ca userB claim=$cb; without explicit organization scope claim=$(claim_of "$tn")"
    else
      result claim.direct-grant FAIL "userA claim=$ca (want [\"$ALIAS_A\"]) userB claim=$cb (want [\"$ALIAS_B\"]); without organization scope claim=$([ -n "$tn" ] && claim_of "$tn" || echo no-token) (want null)"
    fi
  fi

  codea="$(browser_code "ua$S")"; codeb="$(browser_code "ub$S")"
  tca=""; tcb=""
  [ -n "$codea" ] && tca="$(code_token "$codea")"
  [ -n "$codeb" ] && tcb="$(code_token "$codeb")"
  if [ -z "$tca" ] || [ -z "$tcb" ] || [ -z "$ca" ] || [ -z "$cb" ]; then
    result claim.auth-code INCONCLUSIVE "authorization-code login did not yield tokens (codeA=${codea:+ok} codeB=${codeb:+ok})"
  else
    xa="$(claim_of "$tca")"; xb="$(claim_of "$tcb")"
    if [ "$xa" = "[\"$ALIAS_A\"]" ] && [ "$xb" = "[\"$ALIAS_B\"]" ] && [ "$xa$xb" = "$ca$cb" ]; then
      result claim.auth-code PASS "userA claim=$xa userB claim=$xb; identical to direct grant"
    else
      result claim.auth-code FAIL "userA claim=$xa userB claim=$xb; direct grant gave $ca and $cb"
    fi
  fi

  if set_mapper_org_id true; then
    tid="$(direct_token "ua$S" "openid organization")"
    idc="$(claim_of "$tid")"
    if [ -n "$tid" ] && printf '%s' "$idc" | grep -q "$ORG_A" && printf '%s' "$idc" | grep -q "$ALIAS_A"; then
      result claim.organization-id PASS "addOrganizationId=true gives claim=$idc (alias is the key, id nested; shape changes from array to object)"
    else
      result claim.organization-id FAIL "addOrganizationId=true gave claim=$idc, expected alias and id $ORG_A"
    fi
    set_mapper_org_id false
  else
    result claim.organization-id INCONCLUSIVE "could not update the mapper (http $HTTP_CODE)"
  fi
fi

# ---------------------------------------------------------------- invitations
if [ "$SETUP_OK" = yes ]; then
  # new user
  NE="new$S@$DOM_A"
  tok="$(admin_token)"
  ic="$(curl -sS -m 30 -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $tok" -d "email=$NE" -d firstName=New -d lastName=Person "$ADMIN/organizations/$ORG_A/members/invite-user")"
  if [ "$ic" != 204 ] && [ "$ic" != 404 ] && [ "$ic" != 405 ] && [ "$ic" != 501 ]; then
    result invite.new-user INCONCLUSIVE "invite-user returned unexpected http $ic (not a capability finding)"
  elif [ "$ic" != 204 ]; then
    result invite.new-user FAIL "POST /organizations/{id}/members/invite-user returned $ic (expected 204); fallback: create the user and add it as a member through the Admin API"
  else
    link="$(mail_link "$NE")"
    if [ -z "$link" ]; then
      result invite.new-user INCONCLUSIVE "invite accepted (204) but no Mailpit message for $NE within 30s"
    else
      jar="$WORK/new.jar"; page="$WORK/new.html"; hdr="$WORK/new.hdr"; rm -f "$jar"
      curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" "$link"
      act="$(form_action "$page")"
      if [ -z "$act" ]; then
        result invite.new-user INCONCLUSIVE "invitation link did not lead to a form"
      else
        curl -sS -m 30 -c "$jar" -b "$jar" -D "$hdr" -o "$page" --data-urlencode "username=newuser$S" --data-urlencode "email=$NE" \
          -d firstName=New -d lastName=Person --data-urlencode "password=$PW" --data-urlencode "password-confirm=$PW" "$act"
        nid="$(adm GET "/users?username=newuser$S&exact=true" | jq -r '.[0].id // empty')"
        if [ -z "$nid" ]; then
          result invite.new-user INCONCLUSIVE "registration form submission created no user (http $(head -1 "$hdr" | tr -d '\r'))"
        else
          oa="$(adm GET "/organizations/$ORG_A/members" | jq --arg e "$NE" '[.[]|select(.email==$e)]|length')"
          ob="$(adm GET "/organizations/$ORG_B/members" | jq --arg e "$NE" '[.[]|select(.email==$e)]|length')"
          ev="$(adm GET "/users/$nid" | jq -r .emailVerified)"
          if [ "$oa" = 1 ] && [ "$ob" = 0 ] && [ "$ev" = false ]; then
            result invite.new-user PASS "invite 204, mail link -> registration form -> user created; member of A=$oa, B=$ob, orgs=$(member_aliases "$nid"), emailVerified=$ev; registrationAllowed=false did not block it"
          else
            result invite.new-user FAIL "after registration member of A=$oa, B=$ob (want 1 and 0), emailVerified=$ev (want false)"
          fi
        fi
      fi
    fi
  fi

  # existing user (realm user with no organization yet)
  EE="exist$S@$DOM_A"
  EID="$(create_user "exist$S" "$EE")"
  if [ -z "$EID" ]; then
    result invite.existing-user INCONCLUSIVE "could not create the existing user"
  else
    tok="$(admin_token)"
    ic="$(curl -sS -m 30 -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $tok" -d "email=$EE" "$ADMIN/organizations/$ORG_A/members/invite-user")"
    link=""; [ "$ic" = 204 ] && link="$(mail_link "$EE")"
    if [ "$ic" != 204 ] && [ "$ic" != 404 ] && [ "$ic" != 405 ] && [ "$ic" != 501 ]; then
      result invite.existing-user INCONCLUSIVE "invite-user returned unexpected http $ic (not a capability finding)"
    elif [ "$ic" != 204 ]; then
      result invite.existing-user FAIL "invite-user for an existing user returned $ic; fallback: add the member directly through the Admin API"
    elif [ -z "$link" ]; then
      result invite.existing-user INCONCLUSIVE "invite accepted (204) but no Mailpit message for $EE within 30s"
    else
      jar="$WORK/ex.jar"; page="$WORK/ex.html"; hdr="$WORK/ex.hdr"; rm -f "$jar"
      curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" "$link"
      login_needed=no
      proceed="$(tr '\n' ' ' < "$page" | grep -oE '<a [^>]*href="[^"]*action-token[^"]*"' | head -1 | sed -E 's/.*href="//;s/"$//;s/&amp;/\&/g')"
      if [ -n "$proceed" ]; then
        curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" "$proceed"
      fi
      if tr '\n' ' ' < "$page" | grep -q 'id="password"'; then
        login_needed=yes
        act="$(form_action "$page")"
        curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" --data-urlencode "username=exist$S" --data-urlencode "password=$PW" "$act"
        proceed="$(tr '\n' ' ' < "$page" | grep -oE '<a [^>]*href="[^"]*action-token[^"]*"' | head -1 | sed -E 's/.*href="//;s/"$//;s/&amp;/\&/g')"
        [ -n "$proceed" ] && curl -sS -m 30 -c "$jar" -b "$jar" -L -o "$page" "$proceed"
      fi
      oa="$(adm GET "/organizations/$ORG_A/members" | jq --arg e "$EE" '[.[]|select(.email==$e)]|length')"
      ob="$(adm GET "/organizations/$ORG_B/members" | jq --arg e "$EE" '[.[]|select(.email==$e)]|length')"
      if [ "$oa" = 1 ] && [ "$ob" = 0 ] && [ "$login_needed" = no ]; then
        result invite.existing-user PASS "invite 204, link -> confirmation -> member of A=$oa, B=$ob, orgs=$(member_aliases "$EID"); login required before joining: $login_needed"
      else
        result invite.existing-user FAIL "after following the link member of A=$oa, B=$ob (want 1 and 0); login_needed=$login_needed"
      fi
    fi
  fi
fi

# ---------------------------------------------------------------- per-organization IdP
if [ "$SETUP_OK" = yes ]; then
  adm POST /identity-provider/instances "{\"alias\":\"$IDP\",\"providerId\":\"google\",\"enabled\":true,\"config\":{\"clientId\":\"fake-client\",\"clientSecret\":\"fake-secret\"}}" >/dev/null
  c1=$HTTP_CODE
  adm POST "/organizations/$ORG_A/identity-providers" "\"$IDP\"" >/dev/null; c2=$HTTP_CODE
  if [ "$c1" != 201 ] || { [ "$c2" != 204 ] && [ "$c2" != 201 ]; }; then
    result idp.domain-redirect-a INCONCLUSIVE "could not create or link the IdP (create=$c1 link=$c2)"
    result idp.domain-no-redirect-b INCONCLUSIVE "IdP fixture missing"
    result idp.auto-membership INCONCLUSIVE "IdP fixture missing"
  else
    default_link="$(adm GET "/identity-provider/instances/$IDP" | jq -c '.organizationLinks')"
    adm PUT "/organizations/$ORG_A/identity-providers/$IDP" '{"autoMembership":false,"membershipType":"UNMANAGED"}' >/dev/null; c3=$HTTP_CODE
    idp_rep="$(adm GET "/identity-provider/instances/$IDP" | jq -c '.hideOnLogin=true')"
    adm PUT "/identity-provider/instances/$IDP" "$idp_rep" >/dev/null; c4=$HTTP_CODE
    adm PUT "/organizations/$ORG_A" "{\"id\":\"$ORG_A\",\"name\":\"Org $ALIAS_A\",\"alias\":\"$ALIAS_A\",\"domains\":[{\"name\":\"$DOM_A\",\"identityProviderAlias\":\"$IDP\",\"autoRedirect\":true}]}" >/dev/null; c5=$HTTP_CODE
    final_link="$(adm GET "/identity-provider/instances/$IDP" | jq -c '.organizationLinks')"
    dom="$(adm GET "/organizations/$ORG_A" | jq -c '.domains')"

    if [ "$c3$c4$c5" != "204204204" ]; then
      result idp.domain-redirect-a INCONCLUSIVE "IdP configuration calls failed (link=$c3 idp=$c4 org=$c5)"
      result idp.domain-no-redirect-b INCONCLUSIVE "IdP configuration failed"
      result idp.auto-membership INCONCLUSIVE "IdP configuration failed"
    else
      if identity_first "someone@$DOM_A"; then
        if { [ "$IF_STATUS" = 303 ] || [ "$IF_STATUS" = 302 ]; } && printf '%s' "$IF_LOCATION" | grep -q "/broker/$IDP/login"; then
          # one hop to the broker endpoint only; the Google round trip itself is not exercised
          hop="$(curl -sS -m 30 -o /dev/null -D - -b "$WORK/idf.jar" "$IF_LOCATION" | grep -i '^location:' | head -1 | tr -d '\r' | cut -c1-120)"
          result idp.domain-redirect-a PASS "A address -> http $IF_STATUS to ${IF_LOCATION%%\?*}; broker hop: ${hop:-none}; domains=$dom"
        else
          result idp.domain-redirect-a FAIL "A address was not redirected to /broker/$IDP/login (http $IF_STATUS, location=${IF_LOCATION%%\?*}, password form=$IF_PASSWORD, idp buttons=[$IF_SOCIAL]); domains=$dom"
        fi
      else
        result idp.domain-redirect-a INCONCLUSIVE "could not drive the identity-first login"
      fi
      if identity_first "someone@$DOM_B"; then
        if [ "$IF_STATUS" = 200 ] && [ "$IF_PASSWORD" = yes ] && [ -z "$IF_SOCIAL" ]; then
          result idp.domain-no-redirect-b PASS "B address -> http 200, password form shown, no IdP buttons (hideOnLogin=true on A's IdP); IdP links=$final_link"
        else
          result idp.domain-no-redirect-b FAIL "B address: http $IF_STATUS location=${IF_LOCATION%%\?*} password form=$IF_PASSWORD idp buttons=[$IF_SOCIAL]"
        fi
      else
        result idp.domain-no-redirect-b INCONCLUSIVE "could not drive the identity-first login"
      fi
      if [ "$(printf '%s' "$default_link" | jq -r '.[0].autoMembership')" = true ] && [ "$(printf '%s' "$final_link" | jq -r '.[0].autoMembership')" = false ]; then
        result idp.auto-membership PASS "link default after linking: $default_link; set autoMembership=false/UNMANAGED persists: $final_link. Real Google round trip not exercised (membership consequence of off is inferred, see README)"
      else
        result idp.auto-membership FAIL "expected default autoMembership=true then false after update; default=$default_link final=$final_link"
      fi
    fi
  fi
fi

# ---------------------------------------------------------------- multi-membership
if [ "$SETUP_OK" = yes ]; then
  adm POST "/organizations/$ORG_B/members" "\"$UA\"" >/dev/null; mc=$HTTP_CODE
  if [ "$mc" != 201 ]; then
    if [ "$mc" = 400 ] || [ "$mc" = 409 ] || { [ "$mc" -ge 400 ] && [ "$mc" -lt 500 ] && printf '%s' "$ADM_BODY" | jq -e '.errorMessage' >/dev/null 2>&1; }; then
      result multi.membership PASS "Keycloak refused adding a member of A to B (http $mc): $(printf '%s' "$ADM_BODY" | head -c 150)"
    else
      result multi.membership INCONCLUSIVE "adding the member returned unexpected http $mc (not a capability finding)"
    fi
  else
    tm="$(direct_token "ua$S" "openid organization")"
    tall="$(direct_token "ua$S" "openid organization:*")"
    tone="$(direct_token "ua$S" "openid organization:$ALIAS_B")"
    if [ -z "$tm" ] || [ -z "$tall" ] || [ -z "$tone" ]; then
      result multi.membership INCONCLUSIVE "member added (201) but a token request failed"
    else
      cplain="$(claim_aliases "$tm")"; call="$(claim_aliases "$tall")"; cone="$(claim_aliases "$tone")"
      ev="Admin API allowed A+B (201). Claim by scope: organization=$cplain (raw $(claim_of "$tm")), organization:*=$call, organization:$ALIAS_B=$cone. Keycloak does not enforce one tenant, so the service must forbid a second membership at the source and deny any token whose claim is not exactly one organization matching the user row's tenant"
      case "$cplain" in
        "[\"$ALIAS_A\"]"|"[\"$ALIAS_B\"]") result multi.membership FAIL "plain organization scope silently picked one organization for a two-organization user: $ev" ;;
        *) result multi.membership PASS "$ev" ;;
      esac
    fi
  fi
fi

# ---------------------------------------------------------------- summary
bad=0
for c in $ALL_CHECKS; do
  st="$(status_of $c)"
  if [ "$st" = NONE ]; then
    result "$c" INCONCLUSIVE "did not run (earlier setup failed)"
    bad=1
  elif [ "$st" = INCONCLUSIVE ]; then
    bad=1
  fi
done
if [ "$bad" = 1 ]; then echo "SUMMARY: at least one check is INCONCLUSIVE or did not run"; exit 1; fi
echo "SUMMARY: all checks produced PASS or FAIL"
exit 0
