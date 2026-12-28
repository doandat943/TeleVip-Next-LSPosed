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

    def test_build_group_caption_formats_dev_release_long_and_single_cleanly(self) -> None:
        mod_path = Path("TeleVip-Next-v2.0.0-dev-e0b7ba6.apk")
        pat_path = Path("Telegram-v13.4.6+TeleVip-Next-v2.0.0-dev-e0b7ba6.apk")
        cherry_abi_path = Path("Cherrygram-v13.4.6+TeleVip-Next-v2.0.0-arm64-v8a.apk")
        mod_sz = int(3.85 * 1024 * 1024)
        pat_sz = int(98.5 * 1024 * 1024)

        self.assertIn("Module APK", notify_telegram.describe_apk_item(mod_path, True, mod_sz))
        self.assertIn("Root (LSPosed / Vector)", notify_telegram.describe_apk_item(mod_path, True, mod_sz))
        self.assertIn("Telegram Next APK", notify_telegram.describe_apk_item(pat_path, False, pat_sz))
        self.assertIn("Non-Root (Patched)", notify_telegram.describe_apk_item(pat_path, False, pat_sz))
        cherry_desc = notify_telegram.describe_apk_item(cherry_abi_path, False, pat_sz)
        self.assertIn("Cherrygram Patched APK", cherry_desc)
        self.assertIn("arm64-v8a", cherry_desc)

        entries = [("e0b7ba6", "fix(translator): allow inline bubble translation on outgoing messages")]
        grouped = changelog.group_commits(entries)
        header, footer = notify_telegram._build_header_and_footer(
            "doandat943/TeleVip-Next-LSPosed", "main", "branch", "e0b7ba6", "51697931771"
        )
        messages, short_caption = notify_telegram.build_telegram_messages(
            "doandat943/TeleVip-Next-LSPosed", "main", "branch", "e0b7ba6", "51697931771", grouped
        )
        self.assertIn("TeleVip Next Dev Build", header)
        self.assertNotIn("main", header)

        items_meta = [(mod_path, True, mod_sz), (pat_path, False, pat_sz)]
        cap_dev, send_first = notify_telegram.build_group_caption(
            messages[0], short_caption, header, footer, items_meta
        )
        self.assertFalse(send_first)
        self._assert_valid_chunks([cap_dev], notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self.assertIn("Module APK", cap_dev)
        self.assertIn("Telegram Next APK", cap_dev)
        self.assertNotIn("📦", cap_dev)
        self.assertLess(cap_dev.index("Telegram Next APK"), cap_dev.index("GitHub Actions Run"))

        rel_header, rel_footer = notify_telegram._build_header_and_footer(
            "doandat943/TeleVip-Next-LSPosed", "v2.0.0", "tag", "a1a2680", "51685566825"
        )
        cap_rel, send_rel_first = notify_telegram.build_group_caption(
            "huge changelog", f"{rel_header}{rel_footer}", rel_header, rel_footer, items_meta, compact_only=True
        )
        self.assertFalse(send_rel_first)
        self._assert_valid_chunks([cap_rel], notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self.assertIn("Release", cap_rel)
        self.assertIn("Module APK", cap_rel)
        self.assertNotIn("huge changelog", cap_rel)

        huge_msg = f"{header}\n\n" + ("• fix: long change\n" * 80) + footer
        cap_huge, send_huge_first = notify_telegram.build_group_caption(
            huge_msg, short_caption, header, footer, items_meta
        )
        self.assertTrue(send_huge_first)
        self._assert_valid_chunks([cap_huge], notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self.assertIn("Module APK", cap_huge)
        self.assertNotIn("long change", cap_huge)

        cap_single, send_single_first = notify_telegram.build_group_caption(
            messages[0], short_caption, header, footer, [(mod_path, True, mod_sz)]
        )
        self.assertFalse(send_single_first)
        self.assertNotIn("Module APK", cap_single)

    def test_send_documents_bot_api_sends_media_group_with_caption_on_last_item(self) -> None:
        import json
        import subprocess
        import tempfile

        recorded_cmds: list[list[str]] = []

        def fake_run(cmd, capture_output=True, text=True):
            recorded_cmds.append(cmd)
            return subprocess.CompletedProcess(
                cmd, 0, stdout=json.dumps({"ok": True, "result": [{"message_id": 10}, {"message_id": 11}]}), stderr=""
            )

        with tempfile.TemporaryDirectory() as td:
            f1 = Path(td) / "TeleVip-Next-v2.0.0-dev-abc1234.apk"
            f2 = Path(td) / "Telegram-v13.4.6+TeleVip-Next-v2.0.0-dev-abc1234.apk"
            f1.write_bytes(b"mod")
            f2.write_bytes(b"pat")
            notify_telegram.send_documents_bot_api("tok", "@ch", [f1, f2], "<b>Cap</b>", runner=fake_run)

        self.assertEqual(1, len(recorded_cmds))
        cmd = recorded_cmds[0]
        self.assertTrue(cmd[-1].endswith("/sendMediaGroup"))
        media_idx = cmd.index("--form-string")
        # Find the media JSON argument cleanly
        media_arg = next(arg for arg in cmd if arg.startswith("media="))
        media = json.loads(media_arg[len("media="):])
        self.assertEqual(2, len(media))
        self.assertNotIn("caption", media[0])
        self.assertEqual("<b>Cap</b>", media[1]["caption"])
        self.assertEqual("HTML", media[1]["parse_mode"])
        self.assertIn(f"doc0=@{f1}", cmd)
        self.assertIn(f"doc1=@{f2}", cmd)
        self.assertNotIn("parse_mode=HTML", cmd)
        self.assertIsNotNone(media_idx)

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
            apk = Path(td) / "Telegram-v13.4.6+TeleVip-Next-v2.0.0.apk"
            apk.write_bytes(b"universal-apk")
            notify_telegram.send_documents_mtproto(
                "bot-tok",
                12345,
                "api-hash",
                "@televipnext_assets",
                [apk],
                "<b>Caption</b>",
                client_factory=lambda api_id, api_hash: fake,
            )

        self.assertEqual("bot-tok", fake.started_with)
        self.assertEqual("@televipnext_assets", fake.resolved_target)
        self.assertTrue(fake.disconnected)
        self.assertEqual(1, len(fake.sent))
        sent_path, kwargs = fake.sent[0]
        self.assertTrue(sent_path.endswith("Telegram-v13.4.6+TeleVip-Next-v2.0.0.apk"))
        self.assertEqual("<b>Caption</b>", kwargs["caption"])
        self.assertEqual("html", kwargs["parse_mode"])
        self.assertTrue(kwargs["force_document"])
        self.assertEqual(512, kwargs["part_size_kb"])
        self.assertFalse(kwargs["link_preview"])
        self.assertEqual("Telegram-v13.4.6+TeleVip-Next-v2.0.0.apk", kwargs["attributes"][0].file_name)

    def test_send_documents_mtproto_groups_multiple_apks_into_single_media_group(self) -> None:
        import tempfile

        class _FakeDoc:
            def __init__(self, name: str) -> None:
                self.id = hash(name) & 0xFFFF
                self.access_hash = 42
                self.file_reference = b"ref"

        class _FakeUploaded:
            def __init__(self, name: str) -> None:
                try:
                    from telethon.tl import types as tl_types

                    self.document = tl_types.InputMediaDocument(
                        id=tl_types.InputDocument(
                            id=hash(name) & 0xFFFF,
                            access_hash=42,
                            file_reference=b"ref",
                        )
                    )
                except ImportError:
                    self.document = _FakeDoc(name)

        class _FakeUpdateMsgId:
            def __init__(self, mid: int) -> None:
                self.id = mid

        class _FakeUpdates:
            def __init__(self, ids: list[int]) -> None:
                self.updates = [_FakeUpdateMsgId(i) for i in ids]

        class _FakeGroupClient:
            def __init__(self) -> None:
                self.uploads: list[tuple[str, int | None, str | None]] = []
                self.requests: list[object] = []
                self.disconnected = False
                self._failed_send = False

            async def start(self, bot_token: str) -> None:
                pass

            async def get_input_entity(self, target):
                return ("entity", target)

            async def upload_file(self, path: str, part_size_kb=None, file_name=None):
                self.uploads.append((path, part_size_kb, file_name))
                return ("handle", file_name)

            async def __call__(self, req):
                cls_name = type(req).__name__
                self.requests.append(req)
                if cls_name == "UploadMediaRequest":
                    fname = req.media.attributes[0].file_name
                    return _FakeUploaded(fname)
                if cls_name == "SendMultiMediaRequest":
                    if not self._failed_send:
                        self._failed_send = True
                        raise RuntimeError("transient multi-media error")
                    return _FakeUpdates([101, 102])
                raise AssertionError(f"Unexpected request: {cls_name}")

            async def disconnect(self) -> None:
                self.disconnected = True

        fake = _FakeGroupClient()
        caption_html = '👻 <b>TeleVip Next Dev Build</b> (<code>e0b7ba6</code>)\n<a href="https://example.com">Run</a>'
        with tempfile.TemporaryDirectory() as td:
            f1 = Path(td) / "TeleVip-Next-v2.0.0-dev-e0b7ba6.apk"
            f2 = Path(td) / "Telegram-v13.4.6+TeleVip-Next-v2.0.0-dev-e0b7ba6.apk"
            f1.write_bytes(b"module-apk")
            f2.write_bytes(b"patched-apk")
            notify_telegram.send_documents_mtproto(
                "bot-tok",
                12345,
                "api-hash",
                "@televipnext_assets",
                [f1, f2],
                caption_html,
                client_factory=lambda api_id, api_hash: fake,
            )

        self.assertTrue(fake.disconnected)
        self.assertEqual(2, len(fake.uploads))
        self.assertEqual((str(f1), 512, f1.name), fake.uploads[0])
        self.assertEqual((str(f2), 512, f2.name), fake.uploads[1])

        upload_reqs = [r for r in fake.requests if type(r).__name__ == "UploadMediaRequest"]
        multi_reqs = [r for r in fake.requests if type(r).__name__ == "SendMultiMediaRequest"]
        self.assertEqual(2, len(upload_reqs))
        self.assertEqual(f1.name, upload_reqs[0].media.attributes[0].file_name)
        self.assertEqual(f2.name, upload_reqs[1].media.attributes[0].file_name)
        self.assertEqual(2, len(multi_reqs))  # 1 failed attempt + 1 retry success

        mm = multi_reqs[-1].multi_media
        self.assertEqual(2, len(mm))
        self.assertEqual("", mm[0].message)
        self.assertIsNone(mm[0].entities)
        self.assertIn("TeleVip Next Dev Build", mm[1].message)
        try:
            import telethon  # noqa: F401
        except ImportError:
            pass
        else:
            entity_types = {type(e).__name__ for e in (mm[1].entities or [])}
            self.assertIn("MessageEntityBold", entity_types)
            self.assertIn("MessageEntityCode", entity_types)
            self.assertIn("MessageEntityTextUrl", entity_types)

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

    def test_v201_curated_release_notes_fits_single_caption_with_patched_apk_link(self) -> None:
        curated = changelog.find_curated_release_notes("v2.0.1")
        self.assertIsNotNone(curated)
        assert curated is not None
        patched_url = "https://t.me/televipnext_assets"
        md = changelog.render_release_markdown(
            changelog.GroupedChangelog(),
            repo="doandat943/TeleVip-Next-LSPosed",
            prev_tag="v2.0.0",
            current_tag="v2.0.1",
            curated_md=curated,
            patched_apk_url=patched_url,
        )
        self.assertIn(f"**Patched APK (Non-Root):** {patched_url}", md)
        self.assertIn(
            "**Full Changelog**: https://github.com/doandat943/TeleVip-Next-LSPosed/compare/v2.0.0...v2.0.1",
            md,
        )

        messages, short_caption = notify_telegram.build_curated_telegram_messages(
            "doandat943/TeleVip-Next-LSPosed",
            "v2.0.1",
            "tag",
            "f370367",
            "52227410000",
            curated,
            patched_apk_url=patched_url,
        )
        self.assertEqual(1, len(messages))
        self._assert_valid_chunks(messages, notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self._assert_valid_chunks([short_caption], notify_telegram.TELEGRAM_CAPTION_LIMIT)
        self.assertIn(f'<a href="{patched_url}">Patched APK</a>', messages[0])
        self.assertIn(f'<a href="{patched_url}">Patched APK</a>', short_caption)


if __name__ == "__main__":
    unittest.main()
