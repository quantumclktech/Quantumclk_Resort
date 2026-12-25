# erp-security

Shared security code for every ERP service (2.2-R2, [ADR-007](../../docs/02-architecture/adr/ADR-007-rbac-model.md) §1, D-419). SOW §22 role-based access.

## What it holds
| Class | What | Used by |
|---|---|---|
| `TokenRules` | which Auth0 tokens are accepted: expiry (60 s skew), issuer, audience, `azp` allow-list (empty list accepts nothing); servlet decoder with lazy JWKS | access, guest, lead (servlet); api-gateway (validator only) |
| `Authorities` | `permissions` → `PERM_x` (the only thing access checks use); `https://goldenhills/roles` → `ROLE_x` (display in `/api/v1/me` only) | access, guest, lead |
| `SecurityErrors` | 401 `AUTH_REQUIRED` and 403 `FORBIDDEN` bodies; each service passes its own `ApiError` factory, so the JSON is unchanged | access, guest, lead |
| `@PublicEndpoint` | marks an endpoint open without a token, with a reason | lead-service `POST /api/v1/portal/inquiries` |
| `Scope`, `OutOfScopeException` | the caller's property code, department codes and subject, read only from the token claims `https://goldenhills/property_id` / `https://goldenhills/departments` (2.2-R3, D-422). Missing or malformed claims = empty scope that matches nothing (D-424). `Scope.of(jwt).requireProperty(code)` / `requireDepartment(code)` / `requireOwner(sub)` throw `OutOfScopeException`; each service answers it with its ordinary 404 | services from 2.2-R3 slice 3 on |
| `RoleBundles` + `erp/role-bundles.json` | each staff role's erp-api permissions, copied from `infra/auth0/tenant/tenant.yaml` (infra/auth0 `catalogue.test.mjs` fails if they differ). `isSensitive(role, catalog)` / `sensitiveRoles(catalog)`: roles bundling a sensitive permission (D-440, four-eyes); `holders(permission)` for the Permissions screen (2.2-R6a, D-446). **Changing a role's permissions:** `tenant.yaml` + this file in one PR | access-service `RoleAssignmentPolicy` from 2.2-R6a slice 2 |
| `PermissionCatalog` + `erp/permission-catalog.json` | every permission on Auth0 `erp-api`: module, SOW §22 control, label, description, sensitive, status (ENFORCED: an endpoint checks it; MENU: only shows a menu; RESERVED: granted, feature not built, with `plannedIn`), services; plus the staff menu rules (`anyOf` / `unlessAnyOf`). `PermissionCatalog.load()` validates the file (bad file = clear `IllegalStateException`); `modulesFor(permissions)` gives the menu; `enforcedBy(service)` the codes a service must check (2.2-R4, D-427…D-429). **Adding a permission:** a `tenant.yaml` scope + a row here + its endpoint, in one PR | access-service `/me` from 2.2-R4 slice 3; the build checks from slice 2 |

`erp-security-test` (test scope only): `TestTokens` signs Auth0-shaped tokens with a local key and builds decoders with the production rules; `TestTokens.scoped(claims, property, departments...)` adds the scope claims. `EndpointRules` (ArchUnit 1.5.1, D-230/D-421): every `@RestController` request mapping has `@PreAuthorize` or `@PublicEndpoint`, and no `hasRole`/`hasAnyRole` in annotations or filter chains (servlet and WebFlux); each service runs them in its `EndpointRulesTest`. `PermissionRules` (2.2-R4, D-427/D-231): `endpointsMatchCatalogue(classes, service)` reads every `PERM_x` in the service's compiled classes (annotations and filter-chain strings) and checks it against the catalogue both ways; `generatedChecks(context)` is a JUnit `@TestFactory` that calls each `hasAuthority('PERM_x')` or `hasAnyAuthority('PERM_x', 'PERM_y')` (2.2-R5: denied without all of them, allowed with each alone) endpoint through its security proxy with null arguments, once holding every other catalogue permission (must be refused) and once holding only `x` (must get past the check; the call runs in a rolled-back transaction). Each service runs both in its `PermissionRulesTest`; another `@PreAuthorize` form fails with "extend PermissionRules".

## What it does not hold
Filter chains and paths (each service owns its `SecurityConfig`), the departments and assignments themselves (access-service, 2.2-R3), `perm_version` (2.2-R5).

## Build
From `ERP_DEV/services`: `./mvnw -pl erp-security,erp-security-test -am verify` (CI job `service (erp-security)`). Services: `./mvnw -pl <service> -am verify`. The run scripts install both jars before `spring-boot:run`.

## Changing a rule
A change here changes every service: add a test in `src/test` first, run all modules (`./mvnw verify` from `ERP_DEV/services`), and record the decision in `docs/logs/DECISIONS.md`.
