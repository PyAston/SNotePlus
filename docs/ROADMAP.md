# Roadmap and verification gates

Target: Samsung Notes 4.4.46.22 (444622000). Status is split between model/UI
code, automated checks and physical-device verification. See
[`FEATURES.md`](FEATURES.md) for the full user-facing matrix.

## Stage 0 — repository foundations (done)
- [x] Public repository bootstrap
- [x] Kotlin metadata model for templates/bookmarks
- [x] JVM unit tests and GitHub Actions workflow
- [x] Cover PNG export contract and verified target hash

## Stage 1 — exact target patch bridge (prototype)
- [x] Record package/versionCode/APK hash and DEX integration points
- [x] Experimental Morphe patch module and extension build (CI)
- [x] C01 saved-cover export, user-reported 7/7 device checks
- [x] D00 no-op diagnostic baseline and CORE-01 coexistence constraints
- [ ] Broader device regression for C01 and original-application coexistence

## Stage 2 — custom outline (O01–O07, prototype)
- [x] Stable page-ID outline model with add/rename/delete/indent/outdent/move
- [x] Collapse/expand, drag between siblings, inline editing
- [x] Floating panel, toolbar entry, geometry restoration, theme handling
- [x] JSON backup/restore, Markdown export, import preview and undo
- [x] Search, all-expand/all-collapse, remove-broken-headings batch actions
- [x] Handwriting region retained on outline entries and backups
- [ ] Complete on-device checks from `docs/tests/O04-device-test.md` and `O07-device-test.md`

## Stage 3 — navigation suite (code + model tests)
- [x] Strict JSON codec and versioned link/history stores
- [x] Per-note link index, smallest-region hit test, deterministic overlap ties
- [x] Cross-note outgoing links and backlinks
- [x] Cursor-based jump history with back/forward and bounded storage
- [x] Note-level knowledge graph, focus view, Canvas view, Mermaid/DOT
- [x] Directory/search dialog and bulk outline actions
- [x] Normalized page/region jumps using scroll controller + zoom scroller
- [x] Cross-note deep link and expiring pending target
- [x] Explicit link-tap mode; native writing dispatch untouched when off
- [x] Lasso overflow action: handwriting outline heading or link source
- [ ] On-device verification of composer, zoom-scroller, selection and deeplink timing
- [ ] OCR or body-text heading extraction (explicitly not implemented)
- [ ] Native in-page embedded directory object (explicitly not implemented)

## Stage 4 — PDF TOC bridge
- [x] `tools/pdf_outline.py extract` from PDF bookmarks
- [x] `snoteplus-toc` v1 JSON and in-app import
- [x] `apply-snoteplus` bookmark writer with hierarchy, validation, atomic output
- [x] Automated pypdf tests (4 tests)
- [ ] On-device import preview/acceptance check with exported note backups

## Stage 5 — Samsung account/Cloud (blocked)
- [ ] R01 login — blocked by provider/signature identity
- [ ] R02 account detection — blocked by provider/signature permissions
- [ ] R03 Cloud sync — no supported third-party interface
- [ ] R04 Cloud backup/restore — blocked; local export is not Cloud
- [ ] R05 sharing/collaboration — blocked
- [ ] R06 cross-device sync — blocked; local-only metadata
- [ ] R07 Galaxy AI — unverified and not implemented
- [ ] R08 system app interop — not implemented beyond Samsung Notes' own deeplink

Do not attempt signature bypasses, credential extraction or writes to Samsung's
account/Cloud stores. R09/R10 remain "do no harm": keep official data intact,
store extension metadata separately, and never claim clone restores Cloud access.

## Definition of done
- Automated model, PDF and Android compile checks pass.
- MPP CI build passes.
- Device checklist in `docs/NAVIGATION.md` and existing `docs/tests/*` is run on
  disposable data with the stock app preserved.
- Unverified features are clearly labelled as such in README and FEATURES.
