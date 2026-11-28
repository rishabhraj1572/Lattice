# v1.1 README screenshots

These are genuine captures from the final v1.1 verification run on the `Pixel_9_Pro` Android 16 / API-36 arm64 emulator. They contain only synthetic example content. No real account, credential, pairing QR/link, or live inference is shown.

Each original was proportionally resized from **1280 × 2856** to **600 × 1339** using Lanczos resampling and saved as an optimized PNG. Nothing was cropped, retouched, overlaid, or rewritten. [provenance.json](provenance.json) records complete original paths, original/derivative SHA-256 hashes, dimensions, and file sizes.

| Image | Original capture within `docs/verification/release-1.1/` | Scope |
|---|---|---|
| [new-chat.png](new-chat.png) | `installation/release-launch-settled.png` | Installed optimized-release new-chat screen |
| [chat-light.png](chat-light.png) | `tests/shell-attempt-10/screenshots/release-1.1-shell/shell-light-short.png` | Final debug/test APKs, light shell |
| [chat-dark.png](chat-dark.png) | `tests/shell-attempt-10/screenshots/release-1.1-shell/shell-dark-short.png` | Final debug/test APKs, dark shell |
| [activity-detail.png](activity-detail.png) | `tests/features-attempt-4/screenshots/chat-thinking/chat-expanded-six-tools.png` | Isolated activity test surface, not the whole app shell; explicit response-time fallback |
| [keyboard.png](keyboard.png) | `tests/shell-attempt-10/screenshots/release-1.1-shell/shell-light-keyboard-multiline.png` | Docked IME with an elevated multiline composer; earlier user-owned scroll position |
| [camera-attachments.png](camera-attachments.png) | `tests/camera-attempt-4/screenshots/phase4-camera/two-immediate-attachments.png` | Two immediate emulator-camera attachments with the draft retained |

Original unmodified captures are retained in `lattice-1.1-evidence.zip` and the sealed source archive attached to the v1.1 release. The final debug/test and release hashes, accepted attempts, retained failures, and limitations are described in [the verification narrative](../../verification/release-1.1/README.md).

These images do not establish live-backend inference, physical-camera quality, physical-device/OEM/accessibility coverage, or full optimized-release UI acceptance. The documentation derivatives were created after the local release was sealed; the original delivery was not rebuilt or resealed.
