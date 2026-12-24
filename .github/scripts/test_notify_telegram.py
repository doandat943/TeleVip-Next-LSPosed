#!/usr/bin/env python3
"""Unit tests for Telegram changelog rendering and HTML-safe chunking."""

from __future__ import annotations

import sys
import unittest
from html.parser import HTMLParser
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import changelog
import notify_telegram


class _StrictHtmlValidator(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=False)
        self.stack: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        self.stack.append(tag)

    def handle_endtag(self, tag: str) -> None:
        if not self.stack or self.stack[-1] != tag:
            raise AssertionError(f"Mismatched closing tag </{tag}>; stack={self.stack}")
        self.stack.pop()

    def assert_balanced(self, html_text: str) -> None:
        self.stack.clear()
        self.feed(html_text)
        self.close()
        if self.stack:
            raise AssertionError(f"Unclosed HTML tags: {self.stack}")


class TelegramChangelogTests(unittest.TestCase):
    def _assert_valid_chunks(self, chunks: list[str], limit: int) -> None:
        self.assertTrue(chunks)
        validator = _StrictHtmlValidator()
        for idx, chunk in enumerate(chunks):
            vis_len = changelog.telegram_visible_len(chunk)
            self.assertLessEqual(
                vis_len,
                limit,
                f"Chunk {idx} exceeded visible limit {limit}: {vis_len}",
            )
            validator.assert_balanced(chunk)

    def test_visible_len_counts_utf16_and_ignores_html_markup(self) -> None:
        # 👻 is 2 UTF-16 code units; <b> and &amp; count only as visible text (" & ")
        sample = "👻 <b>A &amp; B</b>"
        # "👻 " (3) + "A & B" (5) = 8 UTF-16 units
        self.assertEqual(8, changelog.telegram_visible_len(sample))

    def test_render_telegram_html_includes_more_than_12_commits_by_default(self) -> None:
        entries = [(f"{i:07x}", f"fix(core): resolve issue number {i}") for i in range(1, 26)]
        grouped = changelog.group_commits(entries)
        rendered = changelog.render_telegram_html(grouped)
        self.assertNotIn("more commits", rendered)
        for sha, _ in entries:
            self.assertIn(sha, rendered)

    def test_short_changelog_fits_single_caption(self) -> None:
        entries = [
            ("aaaa111", "feat(updater): add changelog translation"),
            ("bbbb222", "fix(ui): align RTL bullets"),
        ]
        grouped = changelog.group_commits(entries)
        messages, short_caption = notify_telegram.build_telegram_messages(
            "doandat943/TeleVip-Next-LSPosed", "v1.6.0", "tag", "bbbb222", "42", grouped
        )
        self.assertEqual(1, len(messages))
        self.assertLessEqual(
            changelog.telegram_visible_len(messages[0]),
            notify_telegram.TELEGRAM_CAPTION_LIMIT,
        )
        self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self._assert_valid_chunks([short_caption], notify_telegram.TELEGRAM_CAPTION_LIMIT)

    def test_long_changelog_splits_cleanly_without_losing_commits_or_breaking_html(self) -> None:
        entries = []
        for i in range(1, 65):
            entries.append(
                (
                    f"f{i:06x}",
                    f"feat(mod{i}): add <custom> & improved feature description number {i} with 🚀 details",
                )
            )
        for i in range(1, 46):
            entries.append(
                (
                    f"b{i:06x}",
                    f"fix(bug{i}): resolve edge case <alpha & beta> in component {i} cleanly",
                )
            )

        grouped = changelog.group_commits(entries)
        messages, short_caption = notify_telegram.build_telegram_messages(
            "doandat943/TeleVip-Next-LSPosed",
            "v1.6.0",
            "tag",
            "deadbee",
            "99999",
            grouped,
        )

        self.assertGreater(len(messages), 1)
        self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_MESSAGE_LIMIT)
        self._assert_valid_chunks([short_caption], notify_telegram.TELEGRAM_CAPTION_LIMIT)

        combined = "\n".join(messages)
        for sha, _ in entries:
            self.assertIn(f"<code>{sha}</code>", combined)

        # Header only in first chunk; footer only in final chunk
        self.assertIn("TeleVip Next v1.6.0", messages[0])
        self.assertNotIn("TeleVip Next v1.6.0", messages[-1])
        self.assertIn("GitHub Actions Run", messages[-1])
        self.assertIn("Release", messages[-1])
        self.assertIn("(cont.)</b>", combined)

    def test_fresh_section_at_new_chunk_does_not_get_cont_suffix(self) -> None:
        # Force a small limit so Features fills chunk 1 and Bug Fixes starts chunk 2 fresh
        entries = [
            ("1111111", "feat(a): " + ("alpha " * 25).strip()),
            ("2222222", "fix(b): " + ("beta " * 25).strip()),
        ]
        grouped = changelog.group_commits(entries)
        messages, _ = notify_telegram.build_telegram_messages(
            "org/repo", "main", "branch", "2222222", "10", grouped, message_limit=260
        )
        self._assert_valid_chunks(messages, 260)
        self.assertGreaterEqual(len(messages), 2)
        self.assertIn("<b>Bug Fixes</b>", "\n".join(messages))
        self.assertNotIn("<b>Bug Fixes (cont.)</b>", "\n".join(messages))

    def test_oversized_single_commit_does_not_orphan_header_or_break_html(self) -> None:
        huge_desc = "fix <tag> & " + ("x🚀" * 2500)
        entries = [("abc1234", f"fix(huge): {huge_desc}")]
        grouped = changelog.group_commits(entries)
        messages, _ = notify_telegram.build_telegram_messages(
            "org/repo", "main", "branch", "abc1234", "1", grouped
        )
        self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_MESSAGE_LIMIT)
        self.assertIn("<b>Bug Fixes</b>", messages[0])
        self.assertIn("<code>abc1234</code>", messages[0])

    def test_resolve_documents_supports_primary_plus_extras_and_override(self) -> None:
        import tempfile

        with tempfile.TemporaryDirectory() as td:
            primary = Path(td) / "TeleVip-Next.apk"
            arm64 = Path(td) / "Telegram-Next-arm64-v8a.apk"
            arm32 = Path(td) / "Telegram-Next-armeabi-v7a.apk"
            missing = Path(td) / "does-not-exist.apk"
            for f in (primary, arm64, arm32):
                f.write_bytes(b"apk")

            combined = notify_telegram.resolve_documents(
                True,
                primary_override=primary,
                extra_raw=f"{arm64}\n{arm32}\n{missing}",
            )
            self.assertEqual([primary, arm64, arm32], combined)

            override = notify_telegram.resolve_documents(
                True,
                primary_override=primary,
                docs_override_raw=f"{arm64},{arm32}",
            )
            self.assertEqual([arm64, arm32], override)

            extras_only = notify_telegram.resolve_documents(
                True,
                primary_override=primary,
                extra_raw=str(arm64),
                skip_primary=True,
            )
            self.assertEqual([arm64], extras_only)

    def test_document_caption_formats_multi_and_single_cleanly(self) -> None:
        single = notify_telegram._document_caption("<b>Header</b>", Path("a.apk"), True, 1)
        self.assertEqual("<b>Header</b>", single)

        multi_primary = notify_telegram._document_caption("<b>Header</b>", Path("TeleVip-Next.apk"), True, 3)
        self.assertIn("TeleVip-Next.apk", multi_primary)

        extra = notify_telegram._document_caption("<b>Header</b>", Path("Telegram-Next-arm64-v8a.apk"), False, 3)
        self.assertIn("Telegram-Next-arm64-v8a.apk", extra)

    def test_parse_api_id_handles_valid_and_invalid_values(self) -> None:
        self.assertEqual(123456, notify_telegram.parse_api_id("123456"))
        self.assertEqual(789, notify_telegram.parse_api_id("  789  "))
        self.assertIsNone(notify_telegram.parse_api_id(""))
        self.assertIsNone(notify_telegram.parse_api_id("abc"))
        self.assertIsNone(notify_telegram.parse_api_id("0"))
        self.assertIsNone(notify_telegram.parse_api_id("-42"))

    def test_select_upload_transport_routes_and_validates_limits(self) -> None:
        small = 10 * 1024 * 1024
        large = notify_telegram.BOT_API_MAX_UPLOAD_BYTES + 1
        too_big = notify_telegram.MTPROTO_MAX_UPLOAD_BYTES + 1

        self.assertEqual("bot_api", notify_telegram.select_upload_transport([small], None, ""))
        self.assertEqual("bot_api", notify_telegram.select_upload_transport([small], 123, "hash"))
        self.assertEqual("mtproto", notify_telegram.select_upload_transport([small, large], 123, "hash"))
        self.assertEqual("mtproto", notify_telegram.select_upload_transport([small], 123, "hash", force_mtproto=True))

        with self.assertRaisesRegex(RuntimeError, "TELEGRAM_API_ID"):
            notify_telegram.select_upload_transport([large], None, "")
        with self.assertRaisesRegex(RuntimeError, "TELEGRAM_API_ID"):
            notify_telegram.select_upload_transport([small], 123, "", force_mtproto=True)
        with self.assertRaisesRegex(RuntimeError, "2 GB"):
            notify_telegram.select_upload_transport([too_big], 123, "hash")

    def test_resolve_mtproto_target_handles_username_and_numeric_ids(self) -> None:
        self.assertEqual("@televipnext_assets", notify_telegram.resolve_mtproto_target("tok", "@televipnext_assets"))
        self.assertEqual(
            "@televipnext_assets",
            notify_telegram.resolve_mtproto_target("tok", "-1001234567890", lambda t, c: "@televipnext_assets"),
        )
        self.assertEqual(
            -1001234567890,
            notify_telegram.resolve_mtproto_target("tok", "-1001234567890", lambda t, c: None),
        )

    def test_send_documents_mtproto_retries_and_disconnects(self) -> None:
        import tempfile

        class _FakeMsg:
            def __init__(self, msg_id: int) -> None:
                self.id = msg_id

        class _FakeClient:
            def __init__(self) -> None:
                self.started_with: str | None = None
                self.resolved_target = None
                self.sent: list[tuple[str, dict]] = []
                self.disconnected = False
                self._failed_once = False

            async def start(self, bot_token: str) -> None:
                self.started_with = bot_token

            async def get_input_entity(self, target):
                self.resolved_target = target
                return ("entity", target)

            async def send_file(self, entity, path, **kwargs):
                if not self._failed_once:
                    self._failed_once = True
                    raise RuntimeError("transient network error")
                self.sent.append((path, kwargs))
                return _FakeMsg(777)

            async def disconnect(self) -> None:
                self.disconnected = True

        fake = _FakeClient()
        with tempfile.TemporaryDirectory() as td:
            apk = Path(td) / "Telegram-Next-universal.apk"
            apk.write_bytes(b"universal-apk")
            notify_telegram.send_documents_mtproto(
                "bot-tok",
                12345,
                "api-hash",
                "@televipnext_assets",
                [(apk, "<b>Caption</b>")],
                client_factory=lambda api_id, api_hash: fake,
            )

        self.assertEqual("bot-tok", fake.started_with)
        self.assertEqual("@televipnext_assets", fake.resolved_target)
        self.assertTrue(fake.disconnected)
        self.assertEqual(1, len(fake.sent))
        sent_path, kwargs = fake.sent[0]
        self.assertTrue(sent_path.endswith("Telegram-Next-universal.apk"))
        self.assertEqual("<b>Caption</b>", kwargs["caption"])
        self.assertEqual("html", kwargs["parse_mode"])
        self.assertTrue(kwargs["force_document"])
        self.assertEqual(512, kwargs["part_size_kb"])
        self.assertFalse(kwargs["link_preview"])
        self.assertEqual("Telegram-Next-universal.apk", kwargs["attributes"][0].file_name)

    def test_curated_release_notes_lookup_markdown_and_telegram_formatting(self) -> None:
        import tempfile

        sample_md = (
            "### Highlights\n"
            "- **AI Core:** Multi-provider chat & vision (`GPT / Gemini / Claude`)\n"
            "- **Privacy & Ghost:** Screen Privacy Mode, Hidden Chats & <strict> guards\n\n"
            "### Fixes\n"
            "- Fixed Bubble Translate on R8 clients\n"
        )
        with tempfile.TemporaryDirectory() as td:
            notes_dir = Path(td)
            (notes_dir / "v2.0.0.md").write_text(sample_md, encoding="utf-8")

            self.assertEqual(sample_md.strip(), changelog.find_curated_release_notes("v2.0.0", notes_dir))
            self.assertEqual(sample_md.strip(), changelog.find_curated_release_notes("2.0.0", notes_dir))
            self.assertIsNone(changelog.find_curated_release_notes("v9.9.9", notes_dir))
            self.assertIsNone(changelog.find_curated_release_notes("../v2.0.0", notes_dir))

            md = changelog.render_release_markdown(
                changelog.GroupedChangelog(),
                repo="doandat943/TeleVip-Next-LSPosed",
                prev_tag="v1.5.2",
                current_tag="v2.0.0",
                curated_md=sample_md,
            )
            self.assertIn("### Highlights", md)
            self.assertIn(
                "**Full Changelog**: https://github.com/doandat943/TeleVip-Next-LSPosed/compare/v1.5.2...v2.0.0",
                md,
            )

            messages, short_caption = notify_telegram.build_curated_telegram_messages(
                "doandat943/TeleVip-Next-LSPosed",
                "v2.0.0",
                "tag",
                "abc1234",
                "42",
                sample_md,
            )
            self.assertEqual(1, len(messages))
            self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_CAPTION_LIMIT)
            self._assert_valid_chunks([short_caption], notify_telegram.TELEGRAM_CAPTION_LIMIT)
            self.assertIn("<b>Highlights</b>", messages[0])
            self.assertIn("<b>AI Core:</b>", messages[0])
            self.assertIn("<code>GPT / Gemini / Claude</code>", messages[0])
            self.assertIn("&lt;strict&gt;", messages[0])

    def test_v2_curated_release_notes_file_fits_single_telegram_message(self) -> None:
        curated = changelog.find_curated_release_notes("v2.0.0")
        self.assertIsNotNone(curated)
        assert curated is not None
        messages, short_caption = notify_telegram.build_curated_telegram_messages(
            "doandat943/TeleVip-Next-LSPosed",
            "v2.0.0",
            "tag",
            "abc1234",
            "42",
            curated,
        )
        self.assertEqual(1, len(messages))
        self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_MESSAGE_LIMIT)
        self._assert_valid_chunks([short_caption], notify_telegram.TELEGRAM_CAPTION_LIMIT)


if __name__ == "__main__":
    unittest.main()
