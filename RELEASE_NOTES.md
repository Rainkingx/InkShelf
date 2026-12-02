# ARC v2.1.3 — Metron safety update

This urgent patch protects user accounts from unnecessary Metron API requests.

- One shared request controller for issue covers, characters, events, Discover artwork, radar and connection tests.
- Persistent backoff from both rate-limit windows and Retry-After; no automatic retry loops.
- Conservative rolling request budget and no bulk event artwork prefetch.
- Metron network access starts paused after upgrading. Credentials and cached artwork are retained. Enable it in Menu → Metron only after the account's rate-limit window has reset. Keep it disabled on ARC Dev when using the same account.
- Reading, library, downloads and source artwork remain available independently of Metron.

Install over the existing ARC stable release. The release workflow checks signing certificate, package ID and version against v2.1.2.
