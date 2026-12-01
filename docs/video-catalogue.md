# Beyond the Panels — historical video pilot

This workflow refreshes a bounded Comicstorian discovery cache each day at 04:27 UTC. It keeps up to 400 selected public comic videos, favouring recent uploads and distributing the remainder across older years. It does not publish an entire channel archive, combine channel statistics, or download audiovisual content. Generated data is not committed to Git; the Pages artifact expires after one day and is replaced on the next run. A failed refresh publishes an empty expired snapshot when Pages is available. ARC rejects snapshots older than three days and retains the metadata in memory only; current Pulse feeds and curated links still work. This is a limited app discovery pilot, not a general-purpose API.

## Setup
In this repository's Settings > Pages, select GitHub Actions as the publishing source. Rerun the Refresh ARC video catalogue workflow if the initial deployment failed. The existing YOUTUBE_API_KEY Actions secret is used automatically. Verify the Pages site at https://rainkingx.github.io/InkShelf/ and its snapshot at /youtube/comicstorian.json. No additional provider account required.

The scheduled workflow is on main because GitHub runs schedules on the default branch. It does not change the stable Android code or publish a new APK. Dev client is on inkshelf-2.0. Before stable rollout review YouTube API terms, caching and attribution requirements, and the app privacy disclosure. Do not expand to a complete public API data export. Remove the Pages deployment if discontinuing this feature.
