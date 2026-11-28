# Lattice 0.3.0 verification — 27 November 2026

This is the screenshot-led native redesign scope, not a replacement for historical 0.2.0 evidence. Kotlin/Jetpack Compose, Lattice branding and server-owned execution remain. All prompts, mutations and destructive UI tests used the external synthetic fixture or isolated development engines. Genuine authenticated engines were not used for these tests.

## Evidence map

| Report | Scope |
|---|---|
| [Visual review](visual/README.md) | All eight supplied reference categories, themes, full software IME, 1.5× text, compact/landscape, sampled recordings and remaining deviations |
| [Tests and failures](tests/README.md) | Final 103 JVM cases, lint, 23 Compose cases, draft regression provenance and earlier platform checks |
| [Connection audit](CONNECTIONS.md) | Pinned official contracts, distinct OpenCode pairing/OpenWork host flows, credentials and read-only genuine boundary |
| [Performance](performance/README.md) | Fresh optimized-target metrics, startup overruns, workload definition and measurement limitations |
| [Actual release](release/README.md) | Upgrade smoke, signature/manifest/payload marker checks and sequential memory snapshots |
| [Packaging](packaging/README.md) | Separate deliveries, exclusions, extracted-source build, payload comparison and historical preservation |
| [Persistent checklist](../../REDESIGN_CHECKLIST.md) | Completed work versus remaining acceptance gaps |

## Final production-code evidence

The accepted builds include the entire floating-composer surface cap and settled full-IME whole-composer assertions. Earlier pre-layout/pre-surface-cap captures and performance runs are not final acceptance. The current viewport runner publishes only after both cases, ten fresh captures per viewport, orientation/dimension/hash validation and device-setting restoration succeed.

- JVM: **103 discovered / 91 passed / 12 explicit opt-in skips / zero failures or errors**.
- Lint: **zero errors / 26 warnings per debug and release variant**. Three deprecated-icon compiler sites also remain.
- Compose: **23/23**, 78.926 s. Compact and landscape **1/1 each**; default and 1.5× visual runners **1/1 each**.
- Evidence: 38 visual PNGs, 20 viewport PNGs, eight comparison PNGs, five actual-release PNGs and two walkthrough MP4s. Recording sample sheets are indexed by hashes and timestamps; sampled review is not exhaustive frame-by-frame playback.
- Actual release upgrade/rendering/streaming/terminal-correction/300-message smoke passed. No existing app data was cleared; the other saved profile was not selected, edited or forgotten.
- Optimized-target benchmark **2/2**. Cold initial-display median **111.846 ms**, but **17/17 startup frames had positive overruns**. Expanded-history **1/726 positive overruns** in this run. Neither result proves universal smoothness or improvement over 0.2.0.
- Actual-release median PSS **46.254 MiB idle / 49.271 MiB at 300 messages**, from three sequential snapshots per state in one process, without forced GC.
- Extracted-source offline build: **224 tasks**, **91 JVM passed / 12 live skips**, lint **zero errors / seven warnings** (version hints alone differ). **Strict payload comparison failed**: debug `classes4.dex`, release `classes.dex` and compiled profile differ; neither reproducibility nor semantic equivalence is accepted. Exact archive/privacy/historical-hash checks pass separately; the tested APKs remain unchanged. See [packaging](packaging/README.md).

## Important limits

This remains an engineering preview, not completed acceptance of every original criterion. Large-text conversation content can pass behind translucent floating controls; shadows/type/icons differ from the reference. Physical/OEM devices, TalkBack, optical camera scanning, actual dictation/TTS audio, API 28–35 runtime, tablets/foldables and sustained thermal/battery behavior remain unverified. V1 mode-safe sending is intentionally unsupported. Full-content readiness, streaming latency, profile-benefit comparison and peak/leak memory tests have not been measured. Both release and debug clean-rebuild payload differences remain unresolved, not merely a fresh-signature difference.

The deterministic reconnect draft-loss regression was reproduced and fixed. The original intermittent 600 ms test failure's exact scheduling cause was not proven; the passing diagnostic rerun is retained rather than erased. Persisted drafts are app-private plaintext, not encrypted by the app, and abrupt death before the disk write completes can lose recent input.

Historical genuine evidence supports OpenCode pairing and engine inventory only: seven **engine projects**, 16 Android conversation inventory entries, no message-body reads/prompts/mutations. It does not establish seven OpenWork workspaces or genuine-account inference. Official source revisions are pinned, not described as latest. Historical 0.2.0 delivery bytes and reports remain separate and unchanged.
