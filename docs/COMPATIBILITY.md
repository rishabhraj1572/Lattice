# Compatibility and limitations — 0.7.0 / Phase 7

The historical release includes the original scoped [Phase 7 fixes](PHASE7_CHECKLIST.md).
Historical Phase 5 binaries/evidence below remain separate. That release adds PDF
preview, presentation-viewer handoff and bounded file saving, not PDF model
recognition or a general artifact/browser runtime. Its synthetic picker/viewer
tests are not genuine backend or third-party rendering acceptance. Final focused
emulator run: 20/20 passed; JVM: 192 passed and 12 skipped; debug build/lint passed
with zero errors and 37 lint warnings before the version-only release bump.
The optimized 0.7.0 build passed release JVM tests (192 passed, 12 skipped),
release lint (zero errors, 25 warnings), signature/alignment checks and an
in-place emulator install/startup smoke. This is not optimized-release feature
acceptance or physical-device acceptance; exact scope is in the Phase 7 checklist.

**Current source is newer than `delivery/phase7/`.** The follow-up streams document
downloads/previews without a byte cap, adds clickable PDF/PPT/PPTX labels and narrow
UUID upload-path handling, retains shimmer until owned message loading completes,
and fades content beneath the floating controls. Upload limits and bounded image
decoding are unchanged. No real backend was used for this follow-up; support for
the upload-directory/`sandbox:` mapping is unverified. See the checklist for the
newer debug results; do not attribute them to the unchanged release APK.

**Implemented** is not synonymous with real-server or physical-device acceptance. Fresh results and exact test scopes are in [Phase 5 evidence](verification/phase5-0.6.0/README.md); pending criteria remain in [the ledger](PHASE5_CHECKLIST.md). This is an engineering preview, not a full-release acceptance certificate.

| Area | Scope / limitation |
|---|---|
| Platform | Kotlin/Compose, minSdk 28, compile/target 36. Device evidence: API-36 arm64 emulator only. Physical/OEM, API 28–35, tablet/foldable, TalkBack and 120 Hz remain unverified. |
| Connectivity | Standard TLS, None/Basic/Bearer, native single-use OpenCode pairing/QR and separately configured OpenWork workspace discovery. No OAuth/cookie scraping or certificate bypass. Existing My Openwork profile reused inside the installed UID/keystore only. |
| V2 | Actual audited server: OpenCode V2 2.4.0. Dedicated Phase 4 real prompts exercised admission and completion. Mutation/image results are reported independently; not an arbitrary server-version guarantee. |
| V1 | Read-only under mode-safety policy. Streaming legacy `parts` serialization is fixed/tested, but does not enable mode-safe sending. |
| Chat/Work | Current V2 session-scoped ask-all / allow-all with read-back before send, not artificial system/user prompts. Affirmative Chat approvals are remembered for matching server patterns; Work tools need no approval prompts. Changes are blocked while active. Execution remains server-owned; these rules are not an OS sandbox. |
| Send/recovery | Stable canonical client ID persisted before POST, durable draft/attachment ownership, explicit rejection versus uncertain admission, exact-ID reconciliation and no automatic replay. SSE is not required before POST. Acknowledgement is not model completion. |
| Tunnel reuse | Read-only probes reproduced an eight-second-idle pooled connection failing before response headers. One-second idle retention avoids that observed path; automatic retries remain disabled. Not a guarantee against every network failure. |
| History/streaming | Coalesced SSE, authoritative correction/deduplication, missed-event reconciliation, foreground HTTP fallback, reader-owned scrolling and local cache controls. No full rich artifact/browser runtime. |
| Activity | One consolidated logical-response group with source-backed summary labels and unioned time intervals. No invented hidden reasoning; draw timing is not physical presentation. |
| Edit/regenerate/fork | Same-session staged revert/commit (`files=false`) with tail validation and destructive confirmation; explicit selected-message fork. Dedicated real transport/history contract passed cycle 36; not a universal server/UI guarantee. Uncertain mutations are not replayed. |
| Temporary chat | Normal local history/cache/search excludes its content; recovery retains content-free owned IDs. Server persistence is unavoidable and cleanup best effort when idle/reconnected. Not server ephemerality, remote erasure or encrypted end-to-end chat. |
| Attachments | Sequential private file-backed preparation; 100 files, 20 MiB/file and 128 MiB prepared total. Exact-length single streaming base64 request, no automatic splitting or discard. Backend/tunnel/model limits may be lower and are not advertised by the audited schema. |
| Images/camera | Native external Camera2 capture, preview/retake/confirm, multiple captures, lazy thumbnails, fullscreen zoom/pan/paging and owner-scoped restoration. Resize ≤2560 px, JPEG 92 or alpha PNG. Successful preparation deletes raw captures; failed/cancelled preparation permits retry; abandoned captures prune after 24 h. Camera/video recording is not implemented. |
| 100-image evidence | Client repeated-document preparation/counting-sink serialization plus real 1/5/10/25/50/100 repeated 640×480-image completion (cycle 38, ~1.94 MB wire at 100). Five-image response differed from exact requested phrase. Not varied full-resolution photos, visual comprehension or proof of the 128 MiB server ceiling. |
| Dictation | Android speech recognition, consent/permission, waveform, Cancel/Complete and editable transcription; actionable platform errors. Genuine spoken-audio recognition remains unverified. Response read-aloud controls removed. |
| Preferences | Per-conversation mode/model/variant, settings and themes retained; configuration records filtered from chat rather than synthesized into messages. |
| Background work | Visible opt-in monitoring bounded to one hour; no push or delivery guarantee after force-stop, OS eviction, denied permission or timeout. Local monitor stop does not cancel server work. |
| Rendering | Native Markdown/code/tables/links/diffs subset. No complete CommonMark, LaTeX, Mermaid, embedded HTML, native merge editor, voice conversation or image/video-generation UI. |
| Security/distribution | Keystore-backed local credentials; source archive excludes private runtime state. Local-development release signature only; no production distribution/security certification. |

## Outstanding acceptance — Phase 5

- The reproduced floating three-line overlay is Gboard's `More stylus options` toolbar, confirmed by cycle-22 screenshot/package hierarchy. No system setting was changed to conceal it. This does not prove ownership of an unavailable historical screenshot or constitute full-software-keyboard acceptance.
- Cycle 42's normal `Show on-screen keyboard` action opened floating QWERTY keys, still bottom inset 0. Composer/dictation full-inset checks failed honestly; docked-keyboard layout remains unverified. The other ten dictation tests passed with synthetic callbacks and actual permission UI, not genuine audio.
- Genuine audio, physical/OEM/accessibility/lower-API endurance and varied photograph/model-limit coverage remain open.
- Matched OpenWork versus Android configuration/path timing and isolated client latency have not been established. The retained real transport before/after samples do **not** establish an end-to-end speedup.
- Final image/process recovery and swipe/live-image checks use a synthetic loopback fixture and the isolated debug UID; they do not establish genuine PC↔Android production integration.
- Historical Phase 3 measurements, seals and extracted-source reproducibility limitations remain historical. They are not silently promoted to Phase 4 results. Current binary/install/package checks are recorded separately.
- Emulator harness incident: a restart automatically loaded an old Quick Boot snapshot with neither Lattice target present. User-authorized direct re-pairing restored access and cycles 35/36/38 passed their scoped real checks. This does not recover/certify the former local profile/drafts or establish original end-to-end preservation. See [incident](verification/phase4-0.5.0/HARNESS_INCIDENT.md).
