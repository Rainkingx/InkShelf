#!/usr/bin/env python3
"""Read-only verification of the ARC YouTube Data API credential.

No video data or credential is written to disk, logs or repository history.
This deliberately tests the documented uploads playlist, not web scraping.
"""
import datetime
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

KEY = os.environ.get("YOUTUBE_API_KEY", "").strip()
BASE = "https://www.googleapis.com/youtube/v3/"
HANDLES = ("comicstorian", "comicstorianfullstory", "variant", "comics_explained")
VIDEO_ID = re.compile(r"^[A-Za-z0-9_-]{11}$")
MAX_PAGES = 120


def request(resource, **params):
    if not KEY:
        raise RuntimeError("YOUTUBE_API_KEY is missing from GitHub Actions secrets")
    url = BASE + resource + "?" + urllib.parse.urlencode(params)
    # Send the key in the header rather than the URL. Never log either.
    req = urllib.request.Request(
        url,
        headers={"X-Goog-Api-Key": KEY, "Accept": "application/json"},
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=25) as response:
                return json.load(response)
        except urllib.error.HTTPError as exc:
            if exc.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(2 ** attempt)
                continue
            reason = "unknown"
            try:
                reason = json.load(exc).get("error", {}).get("errors", [{}])[0].get("reason", "unknown")
            except (ValueError, IndexError, TypeError, KeyError):
                pass
            # Only print a known-safe error identifier, never the raw API body.
            if not re.fullmatch(r"[A-Za-z0-9_]{1,100}", str(reason)):
                reason = "unknown"
            raise RuntimeError(f"{resource}: HTTP {exc.code} ({reason})") from None
        except (TimeoutError, urllib.error.URLError):
            if attempt == 2:
                raise RuntimeError(f"{resource}: connection failed") from None
            time.sleep(2 ** attempt)
    raise RuntimeError("API request failed")


def uploads(handle):
    data = request(
        "channels", part="contentDetails", forHandle=handle,
        fields="items(contentDetails/relatedPlaylists/uploads)",
    )
    items = data.get("items", [])
    if len(items) != 1:
        raise RuntimeError(f"@{handle}: channel not resolved")
    playlist = items[0]["contentDetails"]["relatedPlaylists"]["uploads"]
    if not playlist.startswith("UU"):
        raise RuntimeError(f"@{handle}: invalid uploads playlist")
    return playlist


def verify_history(handle, playlist):
    cutoff = datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(days=365)
    seen_tokens = set()
    token = None
    for _ in range(MAX_PAGES):
        params = dict(
            part="contentDetails", playlistId=playlist, maxResults=50,
            fields="nextPageToken,items(contentDetails(videoId,videoPublishedAt))",
        )
        if token:
            params["pageToken"] = token
        page = request("playlistItems", **params)
        for item in page.get("items", []):
            detail = item.get("contentDetails", {})
            if not VIDEO_ID.fullmatch(detail.get("videoId", "")):
                continue
            try:
                published = datetime.datetime.fromisoformat(
                    detail["videoPublishedAt"].replace("Z", "+00:00")
                )
            except (KeyError, TypeError, ValueError):
                continue
            if published < cutoff:
                print(f"PASS @{handle}: upload older than one year found")
                return
        token = page.get("nextPageToken")
        if not token or token in seen_tokens:
            break
        seen_tokens.add(token)
    raise RuntimeError(f"@{handle}: historical upload not found in bounded check")


def main():
    # Verify channel identities with Google rather than trusting guessed IDs.
    for handle in HANDLES:
        playlist = uploads(handle)
        print(f"PASS @{handle}: official uploads playlist resolved", flush=True)
        if handle == "comicstorian":
            verify_history(handle, playlist)
    # Prove the actual ARC use case: a title-specific historical search.
    # One bounded request; never print or persist the returned metadata.
    result = request(
        "search", part="snippet", type="video", maxResults=10,
        q="Blood Hunt comic full story", channelId="UCKxQmKgrkUv4S7P5w0pLayw",
        fields="items(id/videoId,snippet/title)",
    )
    if not any(
        VIDEO_ID.fullmatch(item.get("id", {}).get("videoId", ""))
        for item in result.get("items", [])
    ):
        raise RuntimeError("Title-specific historical search returned no videos")
    print("PASS: title-specific video search returned results")
    print("PASS: historical YouTube metadata is accessible with this credential.")
    print("No video metadata or API key was persisted.")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        # Unexpected exceptions may contain a URL; suppress tracebacks.
        print(str(exc) if isinstance(exc, RuntimeError) else f"Verification failed: {type(exc).__name__}", file=sys.stderr)
        sys.exit(1)
