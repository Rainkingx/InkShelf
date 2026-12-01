# ARC live YouTube search

Optional, read-only discovery of public videos. Playback remains in YouTube.
Uses official YouTube Data API search.list, not a public metadata dump or scraping.

## Deploy

1. Create or sign into a Cloudflare account on the **Free** plan and enable a workers.dev subdomain in Workers & Pages.
2. Create a scoped API token with the Cloudflare **Edit Cloudflare Workers** template for that account (Workers Scripts edit; account read and related permissions required by Wrangler). Do not use a global API key.
3. Add repository Actions secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`. The existing `YOUTUBE_API_KEY` is reused. Never put any of these into the APK or a checked-in file.
4. Rerun the Deploy ARC YouTube search job. Wrangler prints the workers.dev URL; the key is installed in the Worker as an encrypted secret.
5. Verify GET /health returns version 1 and configured true. Perform a real /v1/search request for a known comic and confirm valid results before enabling the app.
6. Set `editorial/youtube-search.json` to `{"version":1,"endpoint":"https://arc-youtube-search.YOUR-SUBDOMAIN.workers.dev"}` on inkshelf-2.0. The endpoint is public, not a secret. ARC Dev reads that config. For stable publication move to a stable-branch configuration and verify privacy/branding requirements.

## Quota and cache

6 requests/minute per IP per Cloudflare region plus a globally enforced cap of 60 upstream calls per Pacific day. Cache keyed by a hash of the search query for 24 hours (empty results 1 hour); expiry enforced on read and by hourly cleanup. No user IP or personal account identifier stored by the service. Cloudflare and Google may process network requests under their respective policies. App sends only public title, year, issue and optional public related character/story term after opt-in. No library list or reading history is transmitted. Separate local Pulse and YouTube search results. No metadata committed to Git history. No videos downloaded. Free-tier quotas still apply. API key restricted to YouTube Data API v3.

The app must not silently call a new third-party service without the user's consent. Disable live search from its shelf. Public release requires checking applicable YouTube terms/branding and ARC privacy disclosures. See https://www.youtube.com/t/terms and https://policies.google.com/privacy.
