# ARC Events feed

ARC reads events-v1.json from this editorial branch. Each event includes complete and essential counts. An event may have no distinct short path (essentialCount 0); then ARC displays the complete list in both modes, as it does for existing bundled guides.

- Increase revision on each edit. Keep schema at 1.
- Use a unique slug for each event; never rename a published slug or reuse an issue id for a different issue. The order of issues is their display order, not their identity.
- For an available issue, seriesPath is a relative BatCave series page and sourcePosition is the original position on the event's published index. Never derive sourcePosition from a reordered feed. For an unavailable issue, omit both so it remains correctly marked unavailable.
- Check every source page against the published total before adding an event. The two seed lists were verified on 4 December 2026 at https://batcave.biz/event/day-of-judgment/ and https://batcave.biz/event/war-of-kings/.
- Do not include comic pages, credentials, signed URLs, or saved HTML. The app uses its installed sources to open chapters.
- Bundled event slugs are reserved. Keep existing feed events present; ARC retains its last valid feed if records are missing or the feed is invalid.
