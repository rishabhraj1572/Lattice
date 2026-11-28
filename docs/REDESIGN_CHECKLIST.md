# Screenshot-led native redesign

Started 27 November 2026. This is a new verification scope; completed 0.2.0 reports and delivery artifacts remain historical and unchanged.

## Safety and baseline
- [x] Inspect all eight supplied references individually before source changes.
- [x] Inspect main Compose shell, theme, settings, activity, Markdown and state handling.
- [x] Confirm synthetic fixture is idle before reset (port 4103, active=0).
- [x] Revalidate pinned official contracts; distinguish OpenCode pairing from explicit OpenWork host discovery. See `verification/redesign-0.3.0/CONNECTIONS.md`.
- [x] Preserve encrypted credentials, one-use redemption, redirect/retry restrictions and save-before-discovery.
- [x] Preserve V2 Chat deny-all / Work ask-all, read-back before send and active-task guards; V1 fail-closed.
- [x] Keep genuine engines (54980/55005) untouched; use only synthetic/isolated services for prompts/mutations.

## Design implementation
- [x] Central neutral light/dark tokens, reference-led typography/spacing/radii/icons and reduced-motion transitions; native rendering differs from the references.
- [x] Lightweight translucent alpha/border/shadow surfaces; no fabricated backdrop blur or full-screen offscreen rendering.
- [x] Empty Chat/Work home, floating navigation and centered animated 164 × 50 dp capsule.
- [x] Expanding composer, mode placeholders, attachments, consent-based Android dictation, send/Stop and full software-IME insets. Real audio remains unverified.
- [x] Floating header, neutral right user bubbles, unboxed assistant prose and compact supported actions.
- [x] Default-collapsed activity, static thinking text, provider-supplied summaries and actual timestamp durations; no fabricated hidden reasoning.
- [x] Rounded syntax-highlighted code, copy/horizontal scrolling and progressive selectable Markdown subset.
- [x] Most-width translated rounded sidebar with supported navigation/search/history; unsupported reference features hidden.
- [x] Gray grouped settings and optional `Local profile`, explicitly not server identity.
- [x] Floating contextual menu, cross-session actions and confirmed deletion.
- [x] Neutral connection surfaces without changing authentication behavior.
- [x] Constrained suggestions reserve header space; multiline input and outer composer surface are capped; settled whole-composer/header/full-IME geometry passes.
- [ ] Eliminate remaining large-text conversation content behind floating controls; achieve broader visual/accessibility acceptance rather than calling this pixel-perfect.

## Verification and delivery
- [x] Final builds, 103 JVM cases (91 passed / 12 opt-in skips), zero failures/errors; lint zero errors / 26 warnings per variant. Not warning-free.
- [x] Final core/redesign Compose 23/23; preserve permissions, streams, Stop, menu/settings, drafts and scroll ownership. Earlier platform checks are separately labelled.
- [x] All eight reference categories, light/dark, full software IME, default/1.5× text, compact/true-landscape; 38 visual + 20 viewport captures and five release captures inspected.
- [x] Eight aspect-preserving system-inset-cropped comparisons inspected, reference identity/email/initials masked. Residual deviations retained, no invented similarity score.
- [x] Two refreshed walkthroughs and ten evenly spaced frames each inspected; transition tests retained. No exhaustive frame-by-frame or artifact-free animation claim.
- [x] Reduced-motion/semantics checks (earlier-code scope) and final reader-owned scroll tests; no TalkBack sign-off.
- [x] Fresh final optimized-target profile/benchmark and actual-release memory; changed workload, startup overruns and unmeasured performance areas disclosed.
- [x] Final debug/release APK signatures/metadata inspected; actual release installed as an upgrade without clearing data, synthetic smoke passed. Tested APKs preserved.
- [x] Separate 0.3.0 source/evidence packages, independent exact hashes/membership/known-private-value checks, seven unchanged historical hashes and explicit final limitations. Standalone final validation receipt records archive scope separately from failed payload reproduction.
- [x] Fresh extracted-source offline build: 224 tasks, 91 JVM passed / 12 deliberate skips, zero-error lint with seven warnings per variant; tested APKs/mapping never replaced.
- [ ] Achieve strict clean-rebuild payload reproducibility or establish behavioral equivalence: debug `classes4.dex`, release `classes.dex`/compiled profile and rebuilt mapping differ; generated Compose differences investigated but precise cause/impact unresolved.
- [ ] Physical/OEM/API-28–35, TalkBack, optical QR, actual dictation/TTS audio, tablet/foldable and endurance acceptance.

## Progress log
- 27 Nov: Continued existing Kotlin/Compose project; no new app or web UI. Audit established structural changes required. Previous 0.2.0 deliverables are not evidence for this redesign.
- 27 Nov: Reproduced deterministic reconnect draft loss and added keyed serialized `DraftStore`, six JVM regressions and targeted instrumentation. Retained intermittent original failure and passing pre-fix diagnostic; exact original scheduling cause remains unproven.
- 27 Nov: Rejected portrait-labelled-landscape and accessory-toolbar evidence. Enabled full Gboard software IME, enforced orientation and fixed constrained suggestion/composer geometry. Rebuilt/refreshed all final UI/viewport/visual/profile/performance/release evidence after the outer-surface cap.
- 27 Nov: Current reports distinguish final-code and earlier platform checks; profile 24,236/1,415 rules, TTID median 111.846 ms with 17/17 startup overruns. Large-text content occlusion remains explicit. Separate archive integrity/privacy/historical-hash validation passes. Extracted-source build passes, but strict release/debug payload comparison fails; failure and generated-code investigation retained without overwriting tested binaries or historical delivery.
