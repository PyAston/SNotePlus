# Phase 1 roadmap

## Stage 0 — repository core (current)
- [x] Public repository bootstrap
- [x] Kotlin metadata model for T03/T04/T05/O01
- [x] JVM unit tests and GitHub Actions test workflow
- [x] Cover PNG export adapter interface (C01)
- [ ] Confirm CI success

## Stage 1 — target reconnaissance
- [ ] Record Samsung Notes package/version/versionCode and all split APK paths
- [ ] Establish stable template ID and page ID in exact target version
- [ ] Locate cover rendering and export interfaces
- [ ] Verify MPP framework dependency/plugin compatibility

## Stage 2 — patch bridge
- [ ] Create standalone Morphe patch module and Android extension
- [ ] Implement safe metadata persistence and migrations
- [ ] Add menu entry points and list refresh
- [ ] Build and install clone APK in a disposable environment

## Stage 3 — delivery
- [ ] T03 rename template end-to-end
- [ ] T04 favorite template end-to-end
- [ ] T05 search templates end-to-end
- [ ] C01 export real composed cover as PNG
- [ ] O01 name bookmarks with stable page IDs
- [ ] Regression tests, user-facing instructions, tagged .mpp release

**Definition of done:** JVM core tests alone do not establish functional Samsung Notes support.
