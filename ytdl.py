"""Lightweight CLI to download YouTube videos and selective playlists in 1080p MP4."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path
from typing import Any

import yt_dlp

DEFAULT_OUTPUT_DIR = Path(__file__).resolve().parent / "downloads"

QUALITY_CHOICES = ("720", "1080", "1440", "best")


def format_for_quality(quality: str = "1080") -> str:
    """Return yt-dlp format selector for the requested max quality."""
    q = (quality or "1080").strip().lower()
    if q == "best":
        return "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
    if q in {"720", "1080", "1440"}:
        return (
            f"bestvideo[height<={q}][ext=mp4]+bestaudio[ext=m4a]/"
            f"bestvideo[height<={q}]+bestaudio/"
            f"best[height<={q}]/best"
        )
    raise ValueError(f"Unsupported quality '{quality}'. Choose from {', '.join(QUALITY_CHOICES)}.")


FORMAT_1080P = format_for_quality("1080")

INVALID_FILENAME_CHARS = re.compile(r'[<>:"/\\|?*\x00-\x1f]')


def sanitize_filename(name: str, fallback: str = "playlist") -> str:
    """Return a Windows-safe directory/file name."""
    cleaned = INVALID_FILENAME_CHARS.sub("_", name or "")
    cleaned = re.sub(r"\s+", " ", cleaned).strip(" .")
    return cleaned or fallback


def format_duration(seconds: int | float | None) -> str:
    """Format duration in seconds to MM:SS or HH:MM:SS."""
    if seconds is None:
        return "--:--"
    total = int(seconds)
    if total < 0:
        return "--:--"
    hours, rem = divmod(total, 3600)
    minutes, secs = divmod(rem, 60)
    if hours:
        return f"{hours}:{minutes:02d}:{secs:02d}"
    return f"{minutes:02d}:{secs:02d}"


def parse_selection(selection_str: str, max_index: int) -> list[int]:
    """Parse a selection string like 'all', '1,3,5-8' into sorted 1-based indices."""
    if max_index < 1:
        raise ValueError("No items available to select.")

    raw = (selection_str or "").strip().lower()
    if not raw:
        raise ValueError("Selection cannot be empty.")

    if raw == "all":
        return list(range(1, max_index + 1))

    selected: set[int] = set()
    tokens = [tok.strip() for tok in re.split(r"[,\s]+", raw) if tok.strip()]
    if not tokens:
        raise ValueError("Selection cannot be empty.")

    for token in tokens:
        if "-" in token:
            parts = token.split("-")
            if len(parts) != 2 or not parts[0].isdigit() or not parts[1].isdigit():
                raise ValueError(f"Invalid range '{token}'. Use format like 2-5.")
            start, end = int(parts[0]), int(parts[1])
            if start > end:
                raise ValueError(f"Invalid range '{token}': start is greater than end.")
            if start < 1 or end > max_index:
                raise ValueError(f"Range '{token}' is out of bounds (1-{max_index}).")
            selected.update(range(start, end + 1))
        else:
            if not token.isdigit():
                raise ValueError(f"Invalid number '{token}'.")
            num = int(token)
            if num < 1 or num > max_index:
                raise ValueError(f"Number {num} is out of bounds (1-{max_index}).")
            selected.add(num)

    return sorted(selected)


def _entry_url(entry: dict[str, Any]) -> str | None:
    """Resolve a playable URL from a flat yt-dlp entry."""
    url = entry.get("webpage_url") or entry.get("url")
    if url and url.startswith("http"):
        return url
    vid = entry.get("id") or url
    if vid:
        return f"https://www.youtube.com/watch?v={vid}"
    return None


def inspect_url(url: str) -> dict[str, Any]:
    """Inspect a YouTube video or playlist URL without downloading."""
    ydl_opts = {
        "extract_flat": "in_playlist",
        "quiet": True,
        "no_warnings": True,
    }
    with yt_dlp.YoutubeDL(ydl_opts) as ydl:
        info = ydl.extract_info(url, download=False)

    if not info:
        raise RuntimeError("Could not retrieve video or playlist information.")

    if "entries" in info:
        items: list[dict[str, Any]] = []
        for idx, entry in enumerate(info.get("entries") or [], start=1):
            if not entry:
                continue
            item_url = _entry_url(entry)
            if not item_url:
                continue
            items.append(
                {
                    "index": idx,
                    "title": entry.get("title") or f"Video {idx}",
                    "url": item_url,
                    "duration": format_duration(entry.get("duration")),
                }
            )
        return {
            "type": "playlist",
            "title": info.get("title") or "Playlist",
            "items": items,
        }

    return {
        "type": "video",
        "title": info.get("title") or "Video",
        "items": [
            {
                "index": 1,
                "title": info.get("title") or "Video",
                "url": info.get("webpage_url") or url,
                "duration": format_duration(info.get("duration")),
            }
        ],
    }


def build_ydl_opts(
    output_dir: Path,
    playlist_index: int | None = None,
    quiet: bool = False,
    quality: str = "1080",
) -> dict[str, Any]:
    """Build yt-dlp options for MP4 download at the requested quality."""
    if playlist_index is not None:
        template = f"{playlist_index:02d} - %(title)s.%(ext)s"
    else:
        template = "%(title)s.%(ext)s"

    return {
        "format": format_for_quality(quality),
        "merge_output_format": "mp4",
        "outtmpl": str(output_dir / template),
        "noplaylist": True,
        "concurrent_fragment_downloads": 4,
        "http_chunk_size": 10 * 1024 * 1024,
        "retries": 10,
        "fragment_retries": 10,
        "quiet": quiet,
        "no_warnings": quiet,
        "noprogress": quiet,
    }


def download_items(
    items: list[dict[str, Any]],
    output_dir: Path,
    is_playlist: bool = False,
    quiet: bool = False,
    quality: str = "1080",
) -> list[str]:
    """Download the given items in MP4. Returns a list of failed titles."""
    output_dir.mkdir(parents=True, exist_ok=True)
    failed: list[str] = []
    total = len(items)
    quality_label = "Best" if quality == "best" else f"{quality}p"

    for pos, item in enumerate(items, start=1):
        title = item["title"]
        if not quiet:
            print(f"\n[{pos}/{total}] Downloading ({quality_label}): {title}")
        opts = build_ydl_opts(
            output_dir=output_dir,
            playlist_index=item["index"] if is_playlist else None,
            quiet=quiet,
            quality=quality,
        )
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                ydl.download([item["url"]])
        except yt_dlp.utils.DownloadError as exc:
            failed.append(title)
            print(f"  [ERROR] Failed '{title}': {exc}", file=sys.stderr)

    return failed


def _prompt_playlist_selection(items: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Display playlist items and prompt the user to select which ones to download."""
    print()
    for item in items:
        print(f"  [{item['index']:>2}] {item['title']} ({item['duration']})")
    print()

    while True:
        try:
            choice = input("Select videos (all, e.g. 1,3,5-8, or q to quit): ").lstrip("\ufeff").strip()
        except (EOFError, KeyboardInterrupt):
            print()
            return []
        if choice.lower() in {"q", "quit", "exit"}:
            return []
        try:
            indices = parse_selection(choice, len(items))
            index_set = set(indices)
            return [item for item in items if item["index"] in index_set]
        except ValueError as err:
            print(f"  Invalid selection: {err}")


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Download YouTube videos or selected playlist items in 1080p MP4."
    )
    parser.add_argument("url", nargs="?", help="YouTube video or playlist URL")
    parser.add_argument(
        "-o",
        "--out",
        type=Path,
        default=DEFAULT_OUTPUT_DIR,
        help=f"Output directory (default: {DEFAULT_OUTPUT_DIR})",
    )
    parser.add_argument(
        "-s",
        "--select",
        default=None,
        help="Playlist selection (e.g. 'all' or '1,3,5-8')",
    )
    parser.add_argument(
        "--quality",
        choices=QUALITY_CHOICES,
        default="1080",
        help="Max video quality: 720, 1080 (default), 1440 (2K), or best",
    )
    parser.add_argument(
        "-q",
        "--quiet",
        action="store_true",
        help="Minimal terminal output",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    url = (args.url or "").strip()
    if not url:
        try:
            url = input("Paste YouTube URL (video or playlist): ").lstrip("\ufeff").strip()
        except (EOFError, KeyboardInterrupt):
            print()
            return 0
    if not url:
        print("No URL provided. Exiting.")
        return 1

    if not args.quiet:
        print("Fetching info...")

    try:
        info = inspect_url(url)
    except Exception as exc:
        print(f"Error inspecting URL: {exc}", file=sys.stderr)
        return 1

    items = info["items"]
    if not items:
        print("No downloadable videos found.")
        return 1

    if info["type"] == "playlist":
        if not args.quiet:
            print(f"Playlist: {info['title']} ({len(items)} videos)")

        if args.select is not None:
            try:
                selected_indices = set(parse_selection(args.select, len(items)))
                selected = [item for item in items if item["index"] in selected_indices]
            except ValueError as err:
                print(f"Invalid --select value: {err}", file=sys.stderr)
                return 1
        else:
            selected = _prompt_playlist_selection(items)

        if not selected:
            print("No videos selected. Exiting.")
            return 0

        target_dir = args.out / sanitize_filename(info["title"])
        failed = download_items(selected, target_dir, is_playlist=True, quiet=args.quiet, quality=args.quality)
    else:
        if not args.quiet:
            print(f"Video: {info['title']} ({items[0]['duration']})")
        target_dir = args.out
        failed = download_items(items, target_dir, is_playlist=False, quiet=args.quiet, quality=args.quality)

    if failed:
        print(f"\nDone with {len(failed)} error(s). Saved to: {target_dir}")
        return 1

    if not args.quiet:
        print(f"\nDone! Saved to: {target_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
