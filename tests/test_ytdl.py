"""Unit tests for ytdl.py."""

from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest

import ytdl


class TestParseSelection:
    def test_all(self):
        assert ytdl.parse_selection("all", 4) == [1, 2, 3, 4]
        assert ytdl.parse_selection(" ALL ", 3) == [1, 2, 3]

    def test_single_and_ranges_deduplicated_and_sorted(self):
        assert ytdl.parse_selection("5, 1-3, 2", 6) == [1, 2, 3, 5]

    def test_invalid_inputs(self):
        with pytest.raises(ValueError):
            ytdl.parse_selection("", 5)
        with pytest.raises(ValueError):
            ytdl.parse_selection("0", 5)
        with pytest.raises(ValueError):
            ytdl.parse_selection("6", 5)
        with pytest.raises(ValueError):
            ytdl.parse_selection("5-2", 5)
        with pytest.raises(ValueError):
            ytdl.parse_selection("abc", 5)


class TestHelpers:
    def test_sanitize_filename(self):
        assert ytdl.sanitize_filename('My: Playlist / Part*1?') == "My_ Playlist _ Part_1_"
        assert ytdl.sanitize_filename("   ...") == "playlist"

    def test_format_duration(self):
        assert ytdl.format_duration(None) == "--:--"
        assert ytdl.format_duration(65) == "01:05"
        assert ytdl.format_duration(3661) == "1:01:01"


class TestInspectAndDownload:
    @patch("ytdl.yt_dlp.YoutubeDL")
    def test_inspect_single_video(self, mock_ydl_cls):
        mock_ydl = MagicMock()
        mock_ydl.__enter__.return_value = mock_ydl
        mock_ydl.extract_info.return_value = {
            "title": "Sample Video",
            "webpage_url": "https://www.youtube.com/watch?v=abc",
            "duration": 125,
        }
        mock_ydl_cls.return_value = mock_ydl

        res = ytdl.inspect_url("https://www.youtube.com/watch?v=abc")
        assert res["type"] == "video"
        assert res["title"] == "Sample Video"
        assert len(res["items"]) == 1
        assert res["items"][0]["duration"] == "02:05"

    @patch("ytdl.yt_dlp.YoutubeDL")
    def test_inspect_playlist(self, mock_ydl_cls):
        mock_ydl = MagicMock()
        mock_ydl.__enter__.return_value = mock_ydl
        mock_ydl.extract_info.return_value = {
            "title": "My Course",
            "entries": [
                {"id": "vid1", "title": "Lesson 1", "duration": 60},
                None,
                {"id": "vid2", "title": "Lesson 2", "duration": 180},
            ],
        }
        mock_ydl_cls.return_value = mock_ydl

        res = ytdl.inspect_url("https://youtube.com/playlist?list=PL123")
        assert res["type"] == "playlist"
        assert res["title"] == "My Course"
        assert [i["index"] for i in res["items"]] == [1, 3]
        assert res["items"][0]["url"] == "https://www.youtube.com/watch?v=vid1"

    def test_build_ydl_opts_1080p(self, tmp_path: Path):
        opts = ytdl.build_ydl_opts(tmp_path, playlist_index=3, quiet=True)
        assert "height<=1080" in opts["format"]
        assert opts["merge_output_format"] == "mp4"
        assert opts["noplaylist"] is True
        assert opts["concurrent_fragment_downloads"] == 4
        assert opts["http_chunk_size"] == 10 * 1024 * 1024
        assert opts["quiet"] is True
        assert opts["outtmpl"].endswith("03 - %(title)s.%(ext)s")

    def test_format_for_quality(self):
        assert "height<=720" in ytdl.format_for_quality("720")
        assert "height<=1440" in ytdl.format_for_quality("1440")
        assert "height<=" not in ytdl.format_for_quality("best")
        with pytest.raises(ValueError):
            ytdl.format_for_quality("999")

    @patch("ytdl.yt_dlp.YoutubeDL")
    def test_download_items_calls_ydl(self, mock_ydl_cls, tmp_path: Path):
        mock_ydl = MagicMock()
        mock_ydl.__enter__.return_value = mock_ydl
        mock_ydl_cls.return_value = mock_ydl

        items = [{"index": 2, "title": "Ep 2", "url": "https://youtu.be/xyz", "duration": "01:00"}]
        failed = ytdl.download_items(items, tmp_path, is_playlist=True, quiet=True)
        assert failed == []
        mock_ydl.download.assert_called_once_with(["https://youtu.be/xyz"])
