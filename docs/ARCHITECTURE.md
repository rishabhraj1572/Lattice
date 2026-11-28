# Architecture and state ownership

## Modules and code map

```text
:app
  LatticeApplication       Room database, settings/cache dependencies
  MainActivity             Edge-to-edge Compose host
  ChatViewModel            StateFlow state, lifecycle, operations, reconciliation
   data/OpenCodeApi          Transport, contract detection, V1/V2 endpoint branches
   data/ConnectionResolver   Strict pairing, encrypted save-before-discovery, workspace routes
   data/ConversationPolicy   Session-scoped permissions and versioned conversation preferences
  data/Models               Serializable normalized models and wire adapters
   data/Storage              Keystore profile vault, DataStore, scoped Room cache
   data/DraftStore           Keyed in-memory drafts, debounce and ordered persistence
  data/FormRules            Conditional visibility, required/type/range validation
   data/AttachmentStore       Sequential file preparation, manifests and capture ownership
   data/StreamingPrompt       Exact-length inline-base64 streaming request body
   data/MessageIds            Canonical timestamp/counter/base62 client identities
  ui/LatticeApp             Drawer/chat/composer, native system integrations
  ui/Sheets                 Connections, models/agents/variants, workspaces, settings
  ui/Approvals              Permission cards and interactive forms
   ui/RichContent            Native text/code/table/link renderer
   ui/ActivityCards          Exposed summaries, real tool states and server timing
    ui/QrScanner              Native camera/gallery QR admission and secure preview
   ui/ImageAttachments       Lazy thumbnails, capture preview and fullscreen viewer
  ui/Theme                  Lattice palette, typography, system-bar contrast
:benchmark
  LatticeBenchmark          Macrobenchmark and profile-generation journeys
  ProcessRestorationTest    Separate-process force-stop/offline restoration test
tools/fixture_server.py     External loopback-only deterministic test server
```

The API adapters are separate V1/V2 mapping paths within `OpenCodeApi` and `Wire`, not separate deployed services. The UI consumes normalized `ChatSession`, `ChatMessage`, `ContentBlock`, `Discovery`, `Approval`, and `PendingForm` models. There is no WebView, browser-based chat shell, third-party app backend, or bundled production fixture.

## Connection and discovery

Paste link, Scan QR and manual entry converge on validated connection profiles. A supported single-use **OpenCode** pairing link or JSON QR payload is redeemed with `Accept: application/json` without redirects or automatic retry. The returned session token is saved as the Basic password for user `opencode`, with service `OpenCode`, before engine discovery. It does **not** automatically discover OpenWork workspaces. Pairing dispatch through secure saving is non-cancellable with a 15-second transport deadline. Only a known failure before dispatch permits trying a QR alternative. The pairing route is never used as an engine API base. Raw link/QR/secret input is not saved in instance state, and populated connection/scanner surfaces use secure-window protection.

An explicit `OpenWork` profile authenticates to its host, reads `/workspaces`, and constructs `/workspace/<id>/opencode2` while retaining the host credential and workspace directory. The inspected upstream accepts client Bearer authentication and substitutes engine Basic credentials in its proxy. This separate host flow is source/fixture-verified, not established by the genuine OpenCode pairing check. See [the pinned connection audit](verification/redesign-0.3.0/CONNECTIONS.md).

An explicit profile supplies base URL, auth mode, credentials, and optional directory. Detection probes V2 `/api/info` or V1 `/global/health` and reads the installed engine's OpenAPI document. A compatible session path must exist. Model/provider availability, selectable agents, projects, commands, and skills are fetched from that server. Unsupported schema changes are not silently treated as compatible.

V2 collection reads follow opaque `cursor.next` values. Only the first request includes ordering; subsequent calls preserve the opaque cursor without repeating `order`. Repeated cursors and excessive pagination are rejected. V1 reads use the captured API's bounded history limit (1,000), a documented scalability limit rather than an invented pagination protocol.

## Server authority and streaming

The server owns sessions, message IDs/content, active state, model/agent assignments, permissions, and form settlement. Lattice does not turn Room into a second authoritative server or synthesize a production model response.

1. Restore cached sessions/current messages/draft before attempting the network handshake.
2. Discover the connected contract and capabilities, then fetch authoritative history, approvals, active sessions, current messages/forms/detail.
3. The UI owns its foreground SSE subscription. Optional background task monitoring owns a separate, visible, connection-scoped data-sync foreground service bounded to one hour; it is not a push service.
4. Coalesce recognized V2 text/reasoning deltas in 32 ms batches. Reconcile structural/execution/idle events rather than polling for each token. Prefer authoritative terminal payloads and prevent stale snapshots/cache loads from overwriting SSE-owned message content. V1 rendering primarily reconciles snapshots and is read-only under the current mode-safety boundary.
5. Deduplicate event IDs in a bounded set and canonicalize messages by ID. An open/reopened SSE stream triggers a fresh snapshot because captured SSE is live-only, not durable replay.
6. Retry an interrupted established SSE connection with bounded exponential backoff plus jitter; stop on authentication failure. A cold offline startup can show the cache but needs the visible **Reconnect** action when connectivity returns. Foreground HTTP reconciliation covers absent live events; submission never waits for SSE readiness.

An epoch prevents operations from an old connection from populating a newly selected profile. Scoped cache keys include profile ID, URL, and directory. Message refreshes check the selected session before updating it. A server-side 404 for a deleted current conversation returns to home and clears that conversation's cached message rows rather than resurrecting it.

Mutating requests are not blindly retried. A durable delivery record owns its canonical client ID/draft/attachments before POST. Exact-ID authoritative reads settle acknowledgement without replay; explicit 400/401/403/413/415/422 rejection without acknowledgement permits safe non-delivery recovery, while unknown results stay uncertain. The HTTP client disables retries and retires idle sockets after one second, based on the measured real-tunnel stale-reuse failure. These controls are not a claim of universal exactly-once delivery.

Navigation, activity recreation, local monitor stop and transport disposal do not interrupt a server-owned task. Only explicit cancellation calls the interrupt endpoint. Running/approval history indicators come from server state. The notification ledger stores scoped IDs/outcomes, not message bodies, and unknown outcomes are not promoted to success. Force-stop prevents local monitoring until Android allows the app to run again.

## Chat and Work enforcement

Current V2 conversations receive ask-all action/resource rules in Chat and allow-all rules in Work. Lattice reads the session policy back before sending, remembers affirmative Chat approvals for matching server request patterns, and blocks mode/model/effort changes while the conversation is running. Work tools run without approval prompts. These are backend permissions, not an agent prompt or the `plan` agent, and not an operating-system sandbox. V1 sending remains fail-closed under the compatibility safety policy. Older phase reports retain their earlier deny-all/ask-all descriptions as historical evidence.

Versioned `metadata.lattice` stores per-conversation mode/model/effort while preserving unrelated metadata. Branches copy these preferences. User-approved remembered permissions and changes from other clients remain server concerns; no global/project permission configuration is rewritten.

## Persistence

- Android Keystore AES-GCM encrypts the complete profile list, including credentials, before DataStore storage. Keys are app-local and non-exported by this implementation.
- DataStore also persists appearance, active profile, last session, selected model, pins, cache preference, optional app-local profile display fields, and per-scope/session drafts. `DraftStore` immediately retains keyed edits in memory, coalesces writes for 350 ms, serializes dispatched writes/clears, and flushes on navigation and backgrounding. Generation guards prevent stale restoration from replacing newer input. Reconnect must not cancel an unsaved draft. Abrupt process death before a completed disk write can still lose the newest keystrokes.
- Room stores serializable session/message snapshots in app-private storage, transactionally replacing each scoped snapshot. The cache is **not encrypted by this app**.
- Disabling caching cancels pending draft persistence and orders the clear after dispatched writes; it also clears local history. Clearing local data does not delete server conversations. Existing displayed content can remain in memory until navigation/restart. The optional local display profile defaults to `Local profile` and is never an authenticated server identity.
- Prepared draft attachments are private files with atomic owner-keyed manifests. Whole-selection preparation is sequential, bounded and cancellation-safe. Normal matching camera reservations restore; stale/different/temporary owners are rejected. A single request streams base64 from files with exact UTF-8 Content-Length. Server history reads can still materialize inline images, so the client ceiling does not guarantee low history-read memory for arbitrary huge server responses.
- Temporary content is excluded from ordinary history/cache/search and persistent drafts/delivery payloads; content-free owned IDs enable best-effort idle/reconnect server cleanup. Server persistence and failed/offline cleanup are disclosed; temporary is not an ephemerality protocol.
- Android cloud backup and device transfer are excluded. This is not end-to-end encryption, remote wipe, or biometric app locking.

## Conversation operations

Create/open/rename/archive/restore/delete target server APIs. Deletion requires a destructive confirmation. Edit and regenerate replace the selected user turn/tail in the same session using `/revert/stage` with `files=false`, exact boundary verification and a separate commit. Explicit destructive-tail confirmation and durable replacement intent precede the edited draft; commit delivery removes replacement state transactionally. A changed tail blocks the operation. Fork is explicit and includes the selected message by using its next history node as the exclusive `before` boundary. Unknown results are not replayed. The current UI is a flat history list, not a full session graph.

Tool approval cards submit explicit deny/once/always decisions. Conditional form rendering validates visible required fields and types/ranges before sending the server-specific answer shape. Settlement conflicts are surfaced, not auto-approved or overwritten.

## Rendering and native integrations

Lazy lists use stable message/session IDs. Reader gestures retain scroll ownership until Jump to latest or manually reaching the bottom. The renderer caches stable Markdown prefixes and reparses changing tails; it supports a deliberate subset and lightweight code coloring, not a full browser, CommonMark engine, or language parser. Only provider-exposed summaries/progress are shown, never invented hidden reasoning; durations require paired server timestamps. Thinking starts collapsed. Reduced motion disables the decorative activity pulse; its status label remains static and readable. Tool details are expandable; session diffs are read-only. Pending approvals/forms occupy bounded scrollable content above the pinned composer. Inline `data:` images are rendered locally; arbitrary remote attachment/image URLs are not automatically fetched.

Conversation loading belongs to the current navigation and owned network snapshot, not cache completion or unrelated action failures. Cached messages can remain visible alongside a shimmer; the genuine empty state and Welcome are suppressed while loading. A non-interactive background gradient overlays the top of the scrolling conversation beneath the floating controls; it does not consume gestures or fade the controls.

Attachment cards expose native file actions; explicit PDF/PPT/PPTX Markdown links open those actions too. Documents stream in cancellable fixed-size chunks to private disk without a download/preview byte cap. Inline base64 is decoded from the existing string without another full-size encoded buffer. Upload admission limits and bounded image decoding are separate and unchanged. Saving stages the complete source before opening the document-picker destination; a source-transfer failure preserves existing destination contents, but a final provider-write failure can leave a partial file. PDF pages render lazily with bounded bitmaps; presentations use a read-only one-file grant to an installed viewer, never server credentials.

Server paths use advertised V2 `/api/fs/read/*` with `location[directory]`, not phone filesystem paths. Explicit `/tmp/opencode/uploads/<UUID>/<filename>` references (including `sandbox:`) select only that UUID upload directory. Other absolute paths remain workspace-confined; traversal and unsupported schemes are rejected. This upload-location mapping is synthetically tested, not verified against a real backend; the public API does not establish a `sandbox:` contract. Explicit HTTPS downloads retain exact-origin credential isolation and redirect refusal. See `PHASE7_CHECKLIST.md` for current-source evidence and the distinction from the unchanged historical 0.7.0 release.

The existing shell retains neutral light/dark tokens, floating native controls, Chat/Work capsule, compact IME-aware composer, rounded finger-tracked sidebar, grouped settings and anchored conversation actions. Translucent fills, hairline borders and restrained shadows are a lightweight fallback, not live backdrop blur. Phase 4 changes interaction/state ownership, not the branding or visual architecture.

Copy uses Android clipboard; share opens the chooser. Photos/Files use native document selection; the in-app camera uses an owned capture destination, single-press capture, immediate attachment, and stale-owner rejection without an extra confirmation step. Fullscreen images support pinch/pan/paging and preserve draft selection. Dictation uses the native recognizer after disclosure, with waveform, Cancel/Complete, editable text and bounded actionable errors. Response speaker actions are removed. Genuine spoken audio and continuous voice conversation are not established.

## Build/performance isolation

`release` uses R8 and resource shrinking. `baseline` shares test-only setup sources and is unminified/nondebuggable; `benchmark` is optimized/nondebuggable. Both use a separate benchmark target application ID. `BenchmarkSetupActivity` and the fixture profile are excluded from debug/release source sets, checked again in packaged manifests/DEX. Profile Installer and compiled baseline assets are present in release. Benchmark runner cleartext exceptions are restricted to loopback/emulator hosts.
