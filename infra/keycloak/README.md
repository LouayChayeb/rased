# Keycloak realm

`rased-realm.json` is imported when the `keycloak` service starts (docker compose, profile `core`)
and by `KeycloakLoginIT`. It holds:

| What | Value |
|---|---|
| Realm | `rased` (issuer `http://localhost:8180/realms/rased`) |
| Roles | `analyst`, `supervisor`, `admin` (people), `channel` (payment channels) |
| Client `rased-ui` | Public client for the Angular app: authorization code + PKCE, redirect `http://localhost:4200/*` |
| Client `rased-channel` | Confidential client for payment channels: client credentials, has the role `channel` |
| Test users | `analyst1`, `analyst2`, `supervisor1`, `supervisor2`, `admin1` (two of each working role, so four-eyes can be tried) |

Every token gets the audience `rased-api`; the backend refuses tokens without it.

Secrets are not in the file. Keycloak fills `${RASED_DEMO_PASSWORD}` (all test users) and
`${RASED_CHANNEL_SECRET}` from the environment, which docker compose takes from `.env`.

The import only runs when the realm doesn't exist yet. After editing the file, recreate the
container: `docker compose --profile core up -d --force-recreate keycloak`.

Get a channel token and send a payment:

```bash
TOKEN=$(curl -s http://localhost:8180/realms/rased/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=rased-channel \
  -d "client_secret=$RASED_CHANNEL_SECRET" | jq -r .access_token)
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/payments/<paymentId>/decision
```
