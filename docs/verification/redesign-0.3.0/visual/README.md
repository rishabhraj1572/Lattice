# Visual and interaction review — 0.3.0

Reviewed 27 November 2026 using final surface-capped debug captures and actual-release smoke captures. All reference exports use synthetic Android content and Lattice branding; original attachments are not packaged.

## Eight-reference review

`../comparisons/01-*.png` through `08-*.png` were each opened and inspected. `tools/compare-redesign.py` crops fixed system-bar regions, uniformly scales each image and letterboxes on a neutral background. It does not stretch aspect ratios, content-align unrelated prose or calculate an invented similarity score. Crop/mask/scale/hash metadata is in `../comparisons/manifest.json`.

| Reference | Reproduced native structure | Deliberate difference / remaining deviation |
|---|---|---|
| Chat home | Empty neutral canvas; floating navigation; centered 164 × 50 dp Chat/Work capsule; bottom suggestions and floating composer | Native icons/type and somewhat stronger shadow; `Ask anything`; no unsupported temporary-chat control |
| Work home | Shared capsule, lower suggestions and `Work with AI` composer | Supported project/build suggestions instead of personal reference prompts; no claim of autonomous authority beyond server permissions |
| Code | Unboxed assistant prose, rounded light syntax-highlighted code, language/copy header and compact actions | Kotlin/table fixture differs from long Markdown reference; native renderer is not full CommonMark |
| Thinking running | Collapsed inline static status and chevron, animated redundant indicator, real Stop | Synthetic provider-exposed activity, not hidden reasoning or a copied illustrative preview card |
| Thinking completed | Collapsed summary and actual paired timestamp duration | Truthful synthetic 1–2 second duration, not the reference's illustrative 72 seconds; failed tool input/error is a real fixture state |
| Sidebar | Most-width sidebar, rounded translated conversation, search/history and bottom actions | Lattice and supported Workspaces/Agents/Archived entries; no fake plugin/schedule controls; row density differs |
| Settings | Gray full-screen background, optional local profile, white grouped rounded rows, circular close | Device-local identity, real connection/model/app controls, no subscription/remote memory claims |
| Conversation menu | Rounded translucent floating menu, icon rows, destructive red Delete | Supported Rename/Branch/View changes replace unsupported Lock/Add-to-project; deletion requires confirmation |

## Final capture coverage

- `standard-*.png`: 19 captures at default system font scale, including light/dark home, full light/dark software IME, sidebar, settings/appearance, code, menu, collapsed/expanded activity, approval and form.
- `large-*.png`: the same 19 categories at **1.5× system font scale**, not a second physical device or tablet.
- `../viewports/compact-*.png`: ten **960 × 1920 px** captures at emulator density 480 (320 dp width).
- `../viewports/landscape-*.png`: ten **2856 × 1280 px** captures with landscape enforced and image width > height verified. Settings/menu scrolling and full-IME multiline composer are included.
- `../release/01-*.png` through `05-*.png`: five actual optimized-release synthetic smoke captures, separately inspected.

Both final viewport cases passed (14.901 s compact / 16.393 s landscape). Both visual runners passed (27.425 s default / 27.387 s 1.5×). Times describe test execution, not app latency. `review-manifest.json` records the 58 visual/viewport capture hashes/dimensions; the viewport manifest also verifies restoration before publication.

The final compact and landscape expanded-composer images were directly checked: the **whole** composer remains below the mode capsule and above the full software IME after settlement. Landscape deliberately constrains the input to a short internally scrolling region. This is not evidence for every IME/OEM combination.

## Recording inspection

`standard-walkthrough.mp4` and `large-walkthrough.mp4` are retained. Ten evenly spaced frames per refreshed recording were extracted and visually inspected in `standard-recording-samples.jpg` and `large-recording-samples.jpg`; exact durations, sample times, dimensions and video hashes are in `review-manifest.json`. They show mode/sidebar/settings/code/theme/draft/activity/form/IME states. Tests also exercise menu, expansion, streaming and reader scroll ownership. The sample sheets do not prove every animation frame is artifact-free or measure frame pacing.

## Corrections and residual issues

Earlier portrait images labelled landscape were rejected, not counted. An accessory/handwriting toolbar was rejected as full-IME evidence; Gboard's hardware-keyboard toolbar was diagnosed and **Show on-screen keyboard** enabled. Later tests require a visible software IME occupying at least 100 dp and 20% of the window, plus settled whole-composer geometry. The home suggestion region now reserves header space and scrolls when constrained. A transient expanded landscape composer/header collision prompted an outer-surface height cap, fresh builds and all final captures/measurements.

The final design is **not pixel-identical or visually flawless**. Native fonts/icons and suggestion text differ; surface shadows can be heavier than the reference and translucent menus show underlying text. At 1.5× text, completed activity/code content can pass behind the floating header/composer, and long sidebar titles ellipsize. Settings and menus need scrolling in compact landscape. These are retained limitations, not an all-viewports accessibility sign-off. No physical/OEM device, TalkBack, tablet/foldable or exhaustive animation review was completed.

## Privacy

The settings reference's identity/email regions and sidebar reference's avatar/initials region are covered **before** resizing. The sidebar mask is normalized `(.595, .90, .72, .97)` against the source image. All eight final exports were directly inspected; no reference identity/email/initials are visible. Product captures contain synthetic fixture text and an anonymous `Local profile`. No original attachment, pairing URL, QR secret or credential file is included in this current evidence scope. Binary known-private-value scans during final packaging are separate from this visual check.
