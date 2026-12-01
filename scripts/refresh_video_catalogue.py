#!/usr/bin/env python3
"""Build a bounded, transient channel-specific cache for ARC discovery.

Never commit generated files or expose credentials. No channel statistics,
descriptions, comments, audio or video files. Fresh public metadata only.
"""
import datetime as dt
import json
import os
import pathlib
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict

KEY = os.environ.get("YOUTUBE_API_KEY", "").strip()
BASE = "https://www.googleapis.com/youtube/v3/"
HANDLE = "comicstorian"
CHANNEL = "UCmA-0j6DRVQWo4skl8Otkiw"
MAX_PAGES = 100
MAX_ROWS = 400
RECENT = 100
ID = re.compile(r"^[A-Za-z0-9_-]{11}$")
CUES = re.compile(r"\b(full story|complete story|comic(?:s)?|history|origin|explained|saga|issue|review|recap|breakdown|interview|story|reading order)\b|#\s*\d+", re.I)
EXCLUDE = re.compile(r"\b(trailer|movie|film|gameplay|unboxing|haul|speculation)\b", re.I)
OUT = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "_site")


def request(resource, **params):
    if not KEY:
        raise RuntimeError("Missing YOUTUBE_API_KEY")
    url = BASE + resource + "?" + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers={"X-Goog-Api-Key": KEY, "Accept": "application/json"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=25) as resp:
                return json.load(resp)
        except urllib.error.HTTPError as exc:
            if exc.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(2 ** attempt)
                continue
            raise RuntimeError(f"{resource}: HTTP {exc.code}") from None
        except (urllib.error.URLError, TimeoutError):
            if attempt == 2:
                raise RuntimeError(f"{resource}: network error") from None
            time.sleep(2 ** attempt)
    raise RuntimeError("Request failed")


def eligible(title):
    return bool(CUES.search(title) and not EXCLUDE.search(title))


def select_rows(rows):
    """Keep new uploads and spread the remaining slots over older years."""
    rows = sorted(rows, key=lambda row: row["publishedAt"], reverse=True)
    result = rows[:RECENT]
    groups = defaultdict(list)
    for row in rows[RECENT:]:
        groups[dt.datetime.fromtimestamp(row["publishedAt"] / 1000, dt.timezone.utc).year].append(row)
    years = sorted(groups, reverse=True)
    # Round robin over year buckets so historical runs aren't crowded out by new ones.
    for i in range(MAX_ROWS):
        for year in years:
            if i < len(groups[year]):
                result.append(groups[year][i])
                if len(result) >= MAX_ROWS:
                    return result
    return result


def collect():
    channels = request("channels", part="contentDetails", forHandle=HANDLE,
                       fields="items(id,contentDetails/relatedPlaylists/uploads)").get("items", [])
    if len(channels) != 1 or channels[0].get("id") != CHANNEL:
        raise RuntimeError("Official channel identity did not match")
    playlist = channels[0]["contentDetails"]["relatedPlaylists"]["uploads"]
    token = None
    tokens = set()
    candidates = {}
    for _ in range(MAX_PAGES):
        args = dict(part="snippet,contentDetails", playlistId=playlist, maxResults=50,
                    fields="nextPageToken,items(snippet/title,contentDetails(videoId,videoPublishedAt))")
        if token:
            args["pageToken"] = token
        page = request("playlistItems", **args)
        for item in page.get("items", []):
            detail = item.get("contentDetails", {})
            video_id = detail.get("videoId", "")
            title = item.get("snippet", {}).get("title", "")
            if not ID.fullmatch(video_id) or not eligible(title):
                continue
            try:
                published = int(dt.datetime.fromisoformat(detail["videoPublishedAt"].replace("Z", "+00:00")).timestamp() * 1000)
            except (KeyError, ValueError, TypeError):
                continue
            candidates[video_id] = {"id": video_id, "publishedAt": published}
        token = page.get("nextPageToken")
        if not token or token in tokens:
            break
        tokens.add(token)
    selected = select_rows(list(candidates.values()))
    if not selected:
        raise RuntimeError("No suitable public comic videos found")
    # Check availability and get current metadata immediately before publication.
    fresh = []
    for offset in range(0, len(selected), 50):
        batch = selected[offset:offset+50]
        result = request("videos", part="snippet,status", id=",".join(row["id"] for row in batch),
                         fields="items(id,snippet(channelId,title,publishedAt,thumbnails/medium/url),status/privacyStatus)")
        for video in result.get("items", []):
            snippet = video.get("snippet", {})
            video_id = video.get("id", "")
            title = snippet.get("title", "")
            if (not ID.fullmatch(video_id) or snippet.get("channelId") != CHANNEL
                    or video.get("status", {}).get("privacyStatus") != "public"
                    or not eligible(title)):
                continue
            try:
                published = int(dt.datetime.fromisoformat(snippet["publishedAt"].replace("Z", "+00:00")).timestamp() * 1000)
            except (KeyError, ValueError, TypeError):
                continue
            row = {"id": video_id, "title": title, "publishedAt": published}
            thumb = snippet.get("thumbnails", {}).get("medium", {}).get("url", "")
            uri = urllib.parse.urlsplit(thumb)
            if uri.scheme == "https" and uri.netloc == "i.ytimg.com":
                row["thumbnail"] = thumb
            fresh.append(row)
    if not fresh:
        raise RuntimeError("No verified public comic videos found")
    return sorted(fresh, key=lambda row: row["publishedAt"], reverse=True)


def publish(rows, generated):
    folder = OUT / "youtube"
    folder.mkdir(parents=True, exist_ok=True)
    raw = json.dumps({"version": 1, "channelId": CHANNEL, "generatedAt": generated,
                      "videos": rows}, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    if len(raw) > 256 * 1024:
        raise RuntimeError("Catalogue exceeded app size limit")
    (folder / "comicstorian.json").write_bytes(raw)
    (OUT / "index.html").write_text(
        '<!doctype html><html lang="en"><meta charset="utf-8"><title>ARC Beyond the Panels</title>'
        '<h1>ARC Beyond the Panels</h1><p>Temporary catalogue for comic discovery in ARC. '
        'Video titles and artwork from YouTube; playback takes place on YouTube. '
        'ARC matches public video titles on-device, does not upload reading history, '
        'and does not store videos or collect YouTube account credentials. '
        'GitHub and YouTube receive standard network requests.</p>'
        '<p><a href="https://www.youtube.com/@comicstorian">Comicstorian on YouTube</a> · '
        '<a href="https://www.youtube.com/t/terms">YouTube Terms</a> · '
        '<a href="https://policies.google.com/privacy">Google Privacy Policy</a> · '
        '<a href="https://github.com/Rainkingx/InkShelf/issues">ARC support</a></p></html>',
        encoding="utf-8")


if __name__ == "__main__":
    try:
        rows = collect()
        publish(rows, int(time.time() * 1000))
        print(f"PASS: {len(rows)} currently public comic videos; temporary channel snapshot generated.")
        print("No video files, secret or API data committed to Git history.")
    except Exception as exc:
        # An expired empty response replaces the previous snapshot if refresh fails.
        publish([], 0)
        print(str(exc) if isinstance(exc, RuntimeError) else f"Refresh failed: {type(exc).__name__}", file=sys.stderr)
        sys.exit(1)
