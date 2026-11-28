# Lattice 1.0 — black-on-white icon refresh

Version remains **1.0**, version code **10**, package `app.lattice`.

The existing geometric Lattice mark is now black (`#000000`) on a white
(`#FFFFFF`) background. Icon geometry and all application behavior are unchanged.
The only application-source edit is the two colors in
`app/src/main/res/drawable/ic_lattice.xml`.

## Build and verification

- Rebuilt the optimized release with JDK 21 using
  `./gradlew :app:lintRelease :app:assembleRelease --console=plain`.
- Release lint has zero errors/fatal issues and 38 existing warnings.
- Verified version/code, non-debuggable package, signature, 16 KiB alignment,
  black/white values in the compiled icon, and exact R8 mapping pairing.
- Full feature instrumentation is not rerun for this resource-only edit; the
  earlier 1.0 test evidence remains historical rather than new icon acceptance.

## Delivery

Use `delivery/1.0-icon-refresh/lattice-1.0-release.apk` for this revision.
The original `delivery/1.0/` and older deliveries are preserved unchanged.
The new folder includes the matching R8 mapping, validation, checksums, and a
source patch against `delivery/1.0/lattice-1.0-source.zip`; it is not a second
full source archive. Installation and visual-check receipts are added separately.

Update in place with `adb -s emulator-5554 install -r
delivery/1.0-icon-refresh/lattice-1.0-release.apk`. Never uninstall or clear data
to resolve a signature mismatch. The existing local-development signing identity
is retained; this is not a store publication. No commit or push is performed.
