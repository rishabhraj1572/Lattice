# Latency evidence and limits

Device: API-36 arm64 Pixel 9 Pro emulator. Real endpoint: existing **My Openwork**, OpenCode V2 2.4.0; model `console-xing/gpt-6.1-sol`, default variant. Credentials/private endpoint are omitted.

## Comparable transport probes (milliseconds)

| Run | Samples | Policy/preparation | POST to ACK | Start through observed idle |
|---|---:|---|---|---|
| Original baseline | 3 | 502.236 / 503.777 / 500.090 | 622.557 / 532.466 / 533.176 | 8080.572 / 5063.102 / 4880.922 |
| After-2 | 3 | 852.917 / 706.513 / 793.023 | 531.403 / 619.033 / 525.626 | 10482.793 / 7347.457 / 6289.691 |
| Canonical-ID contract, cycle 14 | 2 | 712.153 / 712.565 | 541.202 / 530.587 | 8885.241 / 4210.398 |
| Corrected mutation contract, cycle 36 | 4 | Per-operation detail in `real/contract-cycle-36.json` | 534.373 / 533.501 / 551.014 / 550.380 | 10734.317 / 4360.190 / 4310.359 / 4241.813 |

Each acknowledged ID appears once, with zero reported assistant errors. These small samples do **not** establish an end-to-end speedup. Baseline median ACK: 533.176 ms; After-2 median ACK: 531.403 ms. Baseline median observed idle: 5063.102 ms; After-2: 7347.457 ms. Completion varies with remote inference/scheduling and is not isolated client cost. Polling-observed idle is an upper-bound observation, not the instant the screen presented the answer.

## Attributable changes, not invented timing wins

- SSE readiness no longer gates POST. The prior maximum readiness wait was 12 s, not a measured constant cost on every send.
- Durable recovery still runs before POST. Policy reads can run in parallel; required safety work is not skipped to improve a number.
- One-second pool retirement resolves a reproducible idle-reuse path; a fresh connection adds connect/TLS work. No universal network speedup is claimed.
- Synthetic 100-image preparation: 65,143,900 prepared bytes in 4802.183 ms; 86,866,165 bytes streamed in 53.129 ms **to a counting sink**, not over the real network. This repeats one 4096×3072 image and does not measure 100 varied photos, upload/model duration or maximum backend capacity.
- Real small-image cycle 38: 1/5/10/25/50/100 counts, respectively 19,526 / 97,206 / 194,306 / 485,606 / 971,106 / 1,942,106 wire bytes; ACK 758.818 / 929.482 / 866.113 / 1070.289 / 1437.550 / 1770.438 ms. Observed-idle 7918.254 / 8225.056 / 8251.211 / 8581.339 / 16320.446 / 13452.196 ms. All files were restored in history with no reported assistant errors; the five-image reply differed from the exact requested phrase. These single samples are transport/model completion, not visual-comprehension or maximum-byte/varied-photo evidence.

## Measurement definitions

`InteractionMetrics` is opt-in, bounded, timing-only and content/identity-free. It separates feedback state, optimistic draw, session/policy, POST, ACK, first backend event/activity, text received/drawn, completion and terminal reconciliation. Receive-to-draw P95 covers coalesced observed on-screen message draws; it is neither every SSE event nor physical presentation. Offscreen content does not count as visible.

Cycle 22 retained five synthetic UI sends on pre-restoration-fix debug build 17 in `latency/ui-cycle-22.json`. Optimistic draws were 196.156 / 108.721 / 78.723 / 85.494 / 87.772 ms; per-send received-to-draw P95 values were 133.269 / 150.539 / 139.657 / 137.486 / 114.705 ms. These are final reports for five distinct sends, not repeated interim samples or a pooled P95. They do not include real model/network inference or establish acceptance of subsequent source changes.

Cycle 28 retained five distinct synthetic UI sends on build 26 in `latency/ui-cycle-28.json`. Optimistic draws were 54.175 / 38.145 / 32.948 / 34.032 / 32.178 ms; per-send received-to-draw P95 values were 41.065 / 46.027 / 41.954 / 35.949 / 22.988 ms. Only final reports are used; interim reports are excluded. These are emulator Compose draw submissions, not pooled event P95 or physical presentation. Different runtime warmth/load and the small sample prevent attributing the difference from cycle 22 solely to source changes.

Fresh UI timing and matching OpenWork comparison are separate acceptance criteria. No matched OpenWork UI run or isolated physical presentation measurement is currently available. Historical Phase 3 draw/frame measurements are not relabelled as Phase 4 results. Emulator/60 Hz results cannot establish physical 120 Hz behaviour.
