# infra — local development infrastructure

Built in increment 1, slice S1 (2026-11-15). Keycloak removed in 2.0-I8a (2026-12-11, D-399): sign-in is on Auth0, which is hosted, so nothing for it runs here.

| File | What |
|---|---|
| `docker-compose.yml` | PostgreSQL 18.7, Redis 8.10.3, Mailpit 1.33.1, Caddy 2.11.7 (`proxy`: one public origin split by path, `proxy/Caddyfile`, D-124). Ports bind to 127.0.0.1; PostgreSQL is published on **5433** |
| `kafka/` | Kafka 4.4.0 (KRaft, one node, heap 512 MB, limit 1 GB; ADR-008) on `127.0.0.1:9092` for host apps, `kafka:19092` inside Docker. `topics.txt` lists the topics; `create-topics.sh` (one-shot `kafka-init` container) creates each one and its `.dlq` twin, 7-day retention. Auto-create is off. Kafka keeps no business data: the volume `kafkadata` can be deleted at any time |
| `auth0/` | Auth0 tenant configuration as code (connections, apps, APIs, roles, Actions, texts; no secrets). How to deploy and test it: `auth0/README.md`. CI job `auth0-config` checks it |
| `postgres/init/01-service-databases.sh` | First-start script: databases `access_db`, `guest_db`, `lead_db` and `pms_db` (2.3-M2), each with its own login (`access_svc`, `guest_svc`, `lead_svc`, `pms_svc`). Stops with "set X in ERP_DEV/.env" if a password is empty |
| `backups/` | Local, git-ignored database dumps (e.g. the Keycloak dump taken before its removal) |

Run (from the repo root), after putting the variables from `ERP_DEV/.env.example` into your `ERP_DEV/.env`:

```bash
docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml up -d --wait
docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml down        # stop (keeps data)
```

The init script runs only on an empty database volume. On an existing volume, create a new database by hand (DAY-ONE).
