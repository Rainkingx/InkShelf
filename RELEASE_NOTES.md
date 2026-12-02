# ARC v2.2.0 — Beyond the Panels

## Comic details
- A compact initial three-issue view, with See More Issues in groups of three.
- Improved issue artwork batching and cache reuse.
- Save an individual reader page as an issue cover without replacing the series cover.

## Events
- Load the first three reading-order entries and expand in small groups.
- Scope artwork requests to displayed issues.
- Related Events appear below the reading order with a show/hide control.

## Beyond the Panels
- Comic, event and character pages now include relevant creator-hosted video links.
- Ranked issue reviews, story coverage, creator interviews and clearly labelled related videos.
- Curated historical Comicstorian links and an optional, locally matched GitHub-hosted video catalogue. Historical catalogue access requires opt-in; reading history and comic search titles are not sent to the catalogue service.
- Videos may contain spoilers.

## Performance
- Faster startup and Discover preparation, reuse of library snapshots and reduced background work.
- On-device performance diagnostics for startup, memory, artwork cache and network usage.

## Metadata safety
- Metron remains the metadata provider. Experimental VerseDB work is archived separately, not included in this release.
- The persistent shared request budget, backoff and explicit network opt-in introduced in v2.1.3 remain in place. If your account was throttled, leave Metron disabled until the provider's rate-limit window has reset and any account restriction is resolved. Do not enable it simultaneously in ARC Dev and ARC Release with the same account.
- Library, reading and downloads are independent of metadata services.

Install over your existing ARC stable APK. CI checks signing certificate, application ID and version against v2.1.3 before publishing.
