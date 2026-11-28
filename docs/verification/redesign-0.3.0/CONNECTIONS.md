# Connection, pairing, proxy and storage audit — 0.3.0

Audited 27 November 2026. This is a source-pinned and local-test audit, not a new genuine-account execution test. No genuine engine was sent a prompt or mutated during this redesign verification.

## Official provenance

OpenCode source is pinned to **v2.4.0, `44aed4fd144611879046ae923c25541f913780ad`**. The older partial unversioned research snapshot is not authoritative. OpenWork source is pinned to **`d77b4bb4fcb0f9c1e5ef92cfab2d86fd088e2532`**, from `different-ai/openwork`; it is an inspected revision, not a claim to be the newest release.

| Official source | Contract established |
|---|---|
| [OpenCode client guide](https://opencode.ai/docs/build/client) | Network clients connect to the service; consult the installed engine contract for compatibility. |
| [Server protocol](https://github.com/anomalyco/opencode/blob/44aed4fd144611879046ae923c25541f913780ad/packages/protocol/src/groups/server.ts) | `/auth/connect/:code`; API clients receive a token, browser navigation receives a cookie/redirect. |
| [Pairing implementation](https://github.com/anomalyco/opencode/blob/44aed4fd144611879046ae923c25541f913780ad/packages/server/src/pairing.ts) | Random single-use codes, five-minute lifetime. |
| [Connect handler](https://github.com/anomalyco/opencode/blob/44aed4fd144611879046ae923c25541f913780ad/packages/server/src/handlers/server.ts) | JSON versus browser response and consumed/expired-code handling. |
| [Server authentication](https://github.com/anomalyco/opencode/blob/44aed4fd144611879046ae923c25541f913780ad/packages/server/src/auth.ts) | Session token accepted in place of the password; 30-day expiry, tied to the server password. |
| [Official pairing parser tests](https://github.com/anomalyco/opencode/blob/44aed4fd144611879046ae923c25541f913780ad/packages/app/src/servers/connect/pairing.test.ts) | Link and JSON `{code, urls}` inputs; malformed and legacy input distinctions. |
| [OpenWork workspace routes](https://github.com/different-ai/openwork/blob/d77b4bb4fcb0f9c1e5ef92cfab2d86fd088e2532/apps/server/src/routes/core.ts) | Client-authenticated `/workspaces` inventory. |
| [OpenWork auth/proxy](https://github.com/different-ai/openwork/blob/d77b4bb4fcb0f9c1e5ef92cfab2d86fd088e2532/apps/server/src/server.ts) | Client Bearer validation and engine Basic substitution for workspace proxy requests. |

## Two distinct native flows

**OpenCode pairing.** `ConnectionInput` admits a complete HTTPS link or bounded JSON QR payload. Explicitly enabled private-IP development HTTP is a separate insecure transport option. Codes are redacted in errors. The resolver sends `Accept: application/json`, disables redirects/transport retries, bounds the response, and saves the credential through the encrypted profile store before discovery. The resulting service is `OpenCode`, authentication is Basic, username is `opencode`, and the password is the returned token. No OpenWork workspace lookup follows this exchange.

Once a request may have reached the server, an uncertain failure is not replayed. Only a known pre-dispatch failure permits a QR alternative. Cancellation cannot discard a successfully redeemed credential before secure saving; a 15-second transport deadline bounds the exchange. Expired, consumed or unsafely interrupted links require a fresh code. Lattice does not renew a token silently or extract browser cookies.

**Explicit OpenWork host.** A profile with service `OpenWork` uses its configured host credential for `/workspaces`; the resolver selects an advertised ID and constructs `/workspace/<id>/opencode2`, preserving the host URL and workspace directory. The inspected upstream expects a client Bearer token and sets the upstream engine's Basic authentication itself. Lattice does not need the engine password for that route. An arbitrary proxy remains unverified unless it exposes the required contract. The legacy `/opencode` mount is not evidence of safe V1 sending.

## Discovery, execution and persistence

- The installed engine supplies the version/OpenAPI contract, models, providers, agents, effort variants, projects, commands and skills. Lattice does not hardcode an available paid/free model or invent an effort value.
- V2 Chat denies all tools; Work asks. Session policy is read back before send. Running-session guards prevent mode/model/effort changes; V1 sending intentionally fails closed. Fresh isolated policy tests use only test ports/credentials and no inference or tool execution.
- Server sessions/tasks remain server-owned across navigation, reconnect and process death. Only explicit Stop interrupts them. Cached state is not a second execution authority.
- Complete profiles/credentials are Android-Keystore AES-GCM encrypted before DataStore persistence. Cache/history/drafts are app-private **but not encrypted by this app**; backups/transfers are excluded. Local profile display fields are optional and are not server identity. No biometric lock, remote wipe or end-to-end encryption is implied.
- The new keyed draft store preserves edits across reconnect/navigation, coalesces 350 ms writes and serializes clears. Abrupt death before completed disk persistence can still lose the latest input. Attachments are memory-only until sent.

## Evidence boundary and correction

`verification/revision/live-connection-readonly.json` records a prior genuine pairing/engine check; `live-android-readonly.json` records V2 2.4.0, **seven engine projects**, 16 conversation inventory entries, zero message-body reads, zero prompts and zero mutations. Those files do **not** establish seven OpenWork workspaces, nor that OpenCode pairing discovers host workspaces. Previous current-document wording conflated those concepts; the historical evidence is retained unchanged.

Current resolver tests cover strict input/auth/transport/persistence behavior. Synthetic connection/entry/scanner tests exercise native controls, permission/settings recovery and gallery admission. Physical optical scanning, OAuth/browser sign-in, arbitrary proxy deployments and private-content synchronization on genuine accounts remain unverified. Genuine authenticated engines and private runtime credentials were not reused in this continuation.
