#!/usr/bin/env python3
"""Send GitHub Actions build / release APK notifications to a Telegram channel."""

from __future__ import annotations

import asyncio
import html
import json
import os
import re
import shutil
import subprocess
import tempfile
import time
from pathlib import Path
from typing import Callable

import apk_naming
import changelog

RELEASE_APK = Path("app/build/outputs/apk/release/app-release.apk")
DEBUG_APK = Path("app/build/outputs/apk/debug/app-debug.apk")

TELEGRAM_CAPTION_LIMIT = 1024
TELEGRAM_MESSAGE_LIMIT = 4096
BOT_API_MAX_UPLOAD_BYTES = 48 * 1024 * 1024
MTPROTO_MAX_UPLOAD_BYTES = 2000 * 1024 * 1024
MTPROTO_PART_SIZE_KB = 512
_EXPLICIT_ABI_RE = re.compile(r"-(arm64-v8a|armeabi-v7a|x86_64|x86)$")


def _continuation_title(title: str) -> str:
    if title.endswith("</b>"):
        return f"{title[:-4]} (cont.)</b>"
    return f"{title} (cont.)"


def _build_header_and_footer(
    repo: str,
    ref_name: str,
    ref_type: str,
    sha: str,
    run_id: str,
    patched_apk_url: str = "",
) -> tuple[str, str]:
    run_url = f"https://github.com/{repo}/actions/runs/{run_id}"
    release_url = f"https://github.com/{repo}/releases/tag/{ref_name}" if ref_type == "tag" else ""

    if ref_type == "tag":
        header = f"👻 <b>TeleVip Next {html.escape(ref_name)}</b> (<code>{html.escape(sha)}</code>)"
    elif not ref_name or ref_name == "main":
        header = f"👻 <b>TeleVip Next Dev Build</b> (<code>{html.escape(sha)}</code>)"
    else:
        header = f"👻 <b>TeleVip Next Dev Build</b> (<code>{html.escape(ref_name)}</code> @ <code>{html.escape(sha)}</code>)"

    footer = f'\n\n<a href="{html.escape(run_url)}">GitHub Actions Run</a>'
    if release_url:
        footer += f'  |  <a href="{html.escape(release_url)}">Release</a>'
    if patched_apk_url:
        footer += f'  |  <a href="{html.escape(patched_apk_url)}">Patched APK</a>'
    return header, footer


def build_curated_telegram_messages(
    repo: str,
    ref_name: str,
    ref_type: str,
    sha: str,
    run_id: str,
    curated_md: str,
    message_limit: int = TELEGRAM_MESSAGE_LIMIT,
    patched_apk_url: str = "",
) -> tuple[list[str], str]:
    header, footer = _build_header_and_footer(
        repo, ref_name, ref_type, sha, run_id, patched_apk_url=patched_apk_url
    )
    short_caption = f"{header}{footer}"

    sections = changelog.parse_curated_markdown_for_telegram(curated_md)
    if not sections:
        return [f"{header}\n\n• Release build{footer}"], short_caption

    rendered_blocks: list[str] = []
    for title, lines in sections:
        if title and lines:
            rendered_blocks.append(f"{title}\n" + "\n".join(lines))
        elif title:
            rendered_blocks.append(title)
        elif lines:
            rendered_blocks.append("\n".join(lines))
    full_text = f"{header}\n\n" + "\n\n".join(rendered_blocks) + footer
    if changelog.telegram_visible_len(full_text) <= message_limit:
        return [full_text], short_caption

    chunks: list[str] = []
    current = header

    for title, lines in sections:
        if not lines and title:
            sep = "\n\n" if current else ""
            candidate = current + sep + title
            if changelog.telegram_visible_len(candidate) <= message_limit:
                current = candidate
            else:
                if current:
                    chunks.append(current)
                current = title
            continue

        section_started = False
        section_had_output = False
        for line in lines:
            heading = (
                title
                if (title and not section_had_output)
                else (_continuation_title(title) if title else "")
            )
            if not section_started:
                sep = "\n\n" if current else ""
                prefix = f"{sep}{heading}\n" if heading else sep
            else:
                prefix = "\n"

            candidate = current + prefix + line
            if changelog.telegram_visible_len(candidate) <= message_limit:
                current = candidate
                section_started = True
                section_had_output = True
                continue

            if current:
                chunks.append(current)
                current = ""
                section_started = False

            fresh_heading = (
                title
                if (title and not section_had_output)
                else (_continuation_title(title) if title else "")
            )
            current = f"{fresh_heading}\n{line}" if fresh_heading else line
            section_started = True
            section_had_output = True

    if current and changelog.telegram_visible_len(current + footer) <= message_limit:
        chunks.append(current + footer)
    else:
        if current:
            chunks.append(current)
        chunks.append(footer.lstrip("\n"))

    return chunks, short_caption


def build_telegram_messages(
    repo: str,
    ref_name: str,
    ref_type: str,
    sha: str,
    run_id: str,
    grouped: changelog.GroupedChangelog,
    message_limit: int = TELEGRAM_MESSAGE_LIMIT,
    patched_apk_url: str = "",
) -> tuple[list[str], str]:
    header, footer = _build_header_and_footer(
        repo, ref_name, ref_type, sha, run_id, patched_apk_url=patched_apk_url
    )
    short_caption = f"{header}{footer}"

    sections, _ = changelog.telegram_sections(grouped, max_items=None)
    if not sections:
        return [f"{header}\n\n• Build completed{footer}"], short_caption

    full_body = changelog.render_telegram_html(grouped, max_items=None)
    full_text = f"{header}\n\n{full_body}{footer}"
    if changelog.telegram_visible_len(full_text) <= message_limit:
        return [full_text], short_caption

    chunks: list[str] = []
    current = header

    for title, items in sections:
        section_started_in_current = False
        section_had_output = False

        for item in items:
            heading = title if not section_had_output else _continuation_title(title)
            if not section_started_in_current:
                sep = "\n\n" if current else ""
                prefix = f"{sep}{heading}\n"
            else:
                prefix = "\n"

            line = changelog.format_telegram_item(item)
            candidate = current + prefix + line

            if changelog.telegram_visible_len(candidate) <= message_limit:
                current = candidate
                section_started_in_current = True
                section_had_output = True
                continue

            if current == header and not chunks:
                prefix_budget = changelog.telegram_visible_len(current + prefix)
                safe_line = changelog.format_telegram_item(
                    item,
                    max_visible_len=max(16, message_limit - prefix_budget),
                )
                current = current + prefix + safe_line
                section_started_in_current = True
                section_had_output = True
                continue

            if current:
                chunks.append(current)
                current = ""
                section_started_in_current = False

            fresh_heading = title if not section_had_output else _continuation_title(title)
            heading_budget = changelog.telegram_visible_len(fresh_heading + "\n")
            safe_line = changelog.format_telegram_item(
                item,
                max_visible_len=max(16, message_limit - heading_budget),
            )
            current = f"{fresh_heading}\n{safe_line}"
            section_started_in_current = True
            section_had_output = True

    if current and changelog.telegram_visible_len(current + footer) <= message_limit:
        chunks.append(current + footer)
    else:
        if current:
            chunks.append(current)
        chunks.append(footer.lstrip("\n"))

    return chunks, short_caption


def tg_curl_post(
    token: str,
    chat_id: str,
    endpoint: str,
    form_args: list[str],
    max_time: int = 120,
    include_parse_mode: bool = True,
    runner: Callable[..., subprocess.CompletedProcess[str]] = subprocess.run,
) -> None:
    base_args = [
        "curl", "-sS", "-f",
        "-4", "--http1.1",
        "--connect-timeout", "15",
        "--max-time", str(max_time),
        "--retry", "4",
        "--retry-all-errors",
        "--retry-delay", "3",
        "--form-string", f"chat_id={chat_id}",
    ]
    if include_parse_mode:
        base_args.extend(["--form-string", "parse_mode=HTML"])
    res = runner(
        [
            *base_args,
            *form_args,
            f"https://api.telegram.org/bot{token}/{endpoint}",
        ],
        capture_output=True,
        text=True,
    )
    if res.returncode != 0:
        raise RuntimeError(f"curl {endpoint} failed: {res.stderr}")
    data = json.loads(res.stdout)
    if not data.get("ok"):
        raise RuntimeError(f"Telegram {endpoint} failed: {data}")
    result = data.get("result")
    if isinstance(result, list):
        msg_ids = [m.get("message_id") for m in result if isinstance(m, dict)]
        print(f"Telegram {endpoint} ok:", msg_ids)
    elif isinstance(result, dict):
        print(f"Telegram {endpoint} ok:", result.get("message_id"))
    else:
        print(f"Telegram {endpoint} ok")


def tg_post_message(token: str, chat_id: str, text: str) -> None:
    tg_curl_post(
        token,
        chat_id,
        "sendMessage",
        [
            "--form-string", f"text={text}",
            "--form-string", "disable_web_page_preview=true",
        ],
        max_time=60,
    )


def send_messages(token: str, chat_id: str, messages: list[str]) -> None:
    for idx, msg in enumerate(messages):
        if idx > 0:
            time.sleep(0.3)
        tg_post_message(token, chat_id, msg)


def parse_document_paths(raw: str) -> list[Path]:
    paths: list[Path] = []
    if not raw:
        return paths
    for line in raw.replace(",", "\n").splitlines():
        item = line.strip()
        if not item:
            continue
        p = Path(item)
        if p.is_file():
            paths.append(p)
        else:
            print(f"Warning: document path not found, skipping: {p}")
    return paths


def resolve_documents(
    has_signed: bool,
    primary_override: Path | None = None,
    extra_raw: str = "",
    docs_override_raw: str = "",
    skip_primary: bool = False,
) -> list[Path]:
    if docs_override_raw.strip():
        return parse_document_paths(docs_override_raw)
    docs: list[Path] = []
    if not skip_primary:
        apk_src = primary_override if primary_override is not None else (
            RELEASE_APK if (has_signed and RELEASE_APK.is_file()) else DEBUG_APK
        )
        if apk_src.is_file():
            docs.append(apk_src)
    docs.extend(parse_document_paths(extra_raw))
    return docs


def format_size_human(size_bytes: int) -> str:
    if size_bytes < 1024 * 1024:
        return f"{size_bytes / 1024:.0f} KB"
    mb = size_bytes / (1024 * 1024)
    if mb < 10:
        return f"{mb:.2f} MB"
    return f"{mb:.1f} MB"


def describe_apk_item(doc_path: Path, is_primary: bool, size_bytes: int) -> str:
    size_str = format_size_human(size_bytes)
    if is_primary:
        return f"• <b>Module APK</b> ({size_str}) · Root (LSPosed / Vector)"

    stem = doc_path.stem
    if stem.endswith("-debug"):
        stem = stem[:-6]
    if "+TeleVip-Next" in stem:
        client_part, right_part = stem.split("+TeleVip-Next", 1)
    else:
        client_part, right_part = stem, ""
    client_name = re.sub(r"-v\d.*$", "", client_part).strip("-")
    if not client_name or client_name.lower() == "telegram":
        label = "Telegram Next APK"
    else:
        label = f"{client_name.replace('-', ' ')} Patched APK"

    abi_match = _EXPLICIT_ABI_RE.search(right_part)
    abi_note = f" · {abi_match.group(1)}" if abi_match else ""
    return f"• <b>{html.escape(label)}</b> ({size_str}) · Non-Root (Patched{abi_note})"


def build_group_caption(
    base_text: str,
    short_caption: str,
    header: str,
    footer: str,
    items_meta: list[tuple[Path, bool, int]],
    compact_only: bool = False,
) -> tuple[str, bool]:
    apks_block = (
        "\n".join(describe_apk_item(p, prim, sz) for p, prim, sz in items_meta)
        if len(items_meta) > 1
        else ""
    )
    compact = f"{header}\n\n{apks_block}{footer}" if apks_block else short_caption
    if compact_only:
        return compact, False

    if len(items_meta) == 1:
        if changelog.telegram_visible_len(base_text) <= TELEGRAM_CAPTION_LIMIT:
            return base_text, False
        return short_caption, True

    if apks_block:
        if base_text.endswith(footer):
            candidate = base_text[:-len(footer)] + "\n\n" + apks_block + footer
        else:
            candidate = base_text + "\n\n" + apks_block
        if changelog.telegram_visible_len(candidate) <= TELEGRAM_CAPTION_LIMIT:
            return candidate, False
    return compact, True


def send_documents_bot_api(
    token: str,
    chat_id: str,
    doc_paths: list[Path],
    caption: str,
    runner: Callable[..., subprocess.CompletedProcess[str]] = subprocess.run,
) -> None:
    if not doc_paths:
        return
    if len(doc_paths) == 1:
        tg_curl_post(
            token,
            chat_id,
            "sendDocument",
            [
                "--form-string", f"caption={caption}",
                "-F", f"document=@{doc_paths[0]}",
            ],
            max_time=300,
            runner=runner,
        )
        return

    media_items: list[dict[str, str]] = []
    form_args: list[str] = []
    for idx, doc_path in enumerate(doc_paths):
        attach_name = f"doc{idx}"
        item: dict[str, str] = {
            "type": "document",
            "media": f"attach://{attach_name}",
        }
        if idx == len(doc_paths) - 1:
            item["caption"] = caption
            item["parse_mode"] = "HTML"
        media_items.append(item)
        form_args.extend(["-F", f"{attach_name}=@{doc_path}"])

    tg_curl_post(
        token,
        chat_id,
        "sendMediaGroup",
        ["--form-string", f"media={json.dumps(media_items)}", *form_args],
        max_time=600,
        include_parse_mode=False,
        runner=runner,
    )


def parse_api_id(raw: str) -> int | None:
    s = (raw or "").strip()
    if not s or not s.isdigit():
        return None
    val = int(s)
    return val if val > 0 else None


def select_upload_transport(
    doc_sizes: list[int],
    api_id: int | None,
    api_hash: str,
    force_mtproto: bool = False,
) -> str:
    for size_bytes in doc_sizes:
        if size_bytes > MTPROTO_MAX_UPLOAD_BYTES:
            raise RuntimeError(
                f"Document size {size_bytes / (1024 * 1024):.1f} MB exceeds "
                "2 GB Telegram MTProto upload limit"
            )
    needs_mtproto = force_mtproto or any(sz > BOT_API_MAX_UPLOAD_BYTES for sz in doc_sizes)
    if needs_mtproto:
        if api_id and (api_hash or "").strip():
            return "mtproto"
        raise RuntimeError(
            "Document exceeds 50 MB Bot API limit (or MTProto forced); "
            "configure TELEGRAM_API_ID and TELEGRAM_API_HASH"
        )
    return "bot_api"


def tg_get_chat_username(token: str, chat_id: str) -> str | None:
    try:
        res = subprocess.run(
            [
                "curl", "-sS", "-f",
                "-4", "--http1.1",
                "--connect-timeout", "15",
                "--max-time", "30",
                "--form-string", f"chat_id={chat_id}",
                f"https://api.telegram.org/bot{token}/getChat",
            ],
            capture_output=True,
            text=True,
        )
        if res.returncode != 0:
            return None
        data = json.loads(res.stdout)
        if not data.get("ok"):
            return None
        username = (data.get("result") or {}).get("username")
        if isinstance(username, str) and username.strip():
            return f"@{username.strip().lstrip('@')}"
    except Exception:
        return None
    return None


def resolve_mtproto_target(
    token: str,
    chat_id: str,
    get_chat_username_fn: Callable[[str, str], str | None] = tg_get_chat_username,
) -> str | int:
    target = (chat_id or "").strip()
    if target.startswith("@"):
        return target
    try:
        numeric_id = int(target)
    except ValueError:
        return target
    username = get_chat_username_fn(token, target)
    if username:
        return username
    return numeric_id


def _extract_update_message_ids(result: object) -> list[int]:
    ids: list[int] = []
    for upd in getattr(result, "updates", None) or []:
        mid = getattr(upd, "id", None)
        if isinstance(mid, int):
            ids.append(mid)
            continue
        msg = getattr(upd, "message", None)
        msg_id = getattr(msg, "id", None)
        if isinstance(msg_id, int):
            ids.append(msg_id)
    if not ids and isinstance(getattr(result, "id", None), int):
        ids.append(result.id)
    return list(dict.fromkeys(ids))


def send_documents_mtproto(
    token: str,
    api_id: int,
    api_hash: str,
    chat_id: str,
    doc_paths: list[Path],
    caption: str,
    client_factory: Callable[[int, str], object] | None = None,
    get_chat_username_fn: Callable[[str, str], str | None] = tg_get_chat_username,
) -> None:
    if not doc_paths:
        return
    target = resolve_mtproto_target(token, chat_id, get_chat_username_fn=get_chat_username_fn)

    if client_factory is None:
        from telethon import TelegramClient, functions, types, utils
        from telethon.extensions import html as tg_html
        from telethon.sessions import MemorySession

        client = TelegramClient(
            MemorySession(),
            api_id,
            api_hash,
            connection_retries=5,
            retry_delay=2,
        )
        filename_attr_cls = types.DocumentAttributeFilename
        uploaded_doc_cls = types.InputMediaUploadedDocument
        upload_media_req_cls = functions.messages.UploadMediaRequest
        input_single_media_cls = types.InputSingleMedia
        send_multi_media_req_cls = functions.messages.SendMultiMediaRequest
        get_input_media_fn = utils.get_input_media
        parse_html_fn = tg_html.parse
    else:
        client = client_factory(api_id, api_hash)
        try:
            from telethon import functions, types, utils
            from telethon.extensions import html as tg_html

            filename_attr_cls = types.DocumentAttributeFilename
            uploaded_doc_cls = types.InputMediaUploadedDocument
            upload_media_req_cls = functions.messages.UploadMediaRequest
            input_single_media_cls = types.InputSingleMedia
            send_multi_media_req_cls = functions.messages.SendMultiMediaRequest
            get_input_media_fn = utils.get_input_media
            parse_html_fn = tg_html.parse
        except ImportError:
            class DocumentAttributeFilename:
                def __init__(self, file_name: str) -> None:
                    self.file_name = file_name

            class InputMediaUploadedDocument:
                def __init__(self, file, mime_type: str, attributes, force_file: bool = True) -> None:
                    self.file = file
                    self.mime_type = mime_type
                    self.attributes = attributes
                    self.force_file = force_file

            class UploadMediaRequest:
                def __init__(self, peer, media) -> None:
                    self.peer = peer
                    self.media = media

            class InputSingleMedia:
                def __init__(self, media, message: str, entities=None) -> None:
                    self.media = media
                    self.message = message
                    self.entities = entities

            class SendMultiMediaRequest:
                def __init__(self, peer, multi_media) -> None:
                    self.peer = peer
                    self.multi_media = multi_media

            filename_attr_cls = DocumentAttributeFilename
            uploaded_doc_cls = InputMediaUploadedDocument
            upload_media_req_cls = UploadMediaRequest
            input_single_media_cls = InputSingleMedia
            send_multi_media_req_cls = SendMultiMediaRequest

            def get_input_media_fn(doc):
                return doc

            def parse_html_fn(text: str):
                return text, None

    async def _run_with_retry(label: str, action):
        for attempt in range(1, 4):
            try:
                return await action()
            except Exception as exc:
                if attempt == 3:
                    raise
                wait_s = attempt * 2
                print(
                    f"Warning: MTProto {label} failed (attempt {attempt}/3): "
                    f"{exc}; retrying in {wait_s}s"
                )
                await asyncio.sleep(wait_s)

    async def _upload_all() -> None:
        try:
            await client.start(bot_token=token)
            entity = await client.get_input_entity(target)
            if len(doc_paths) == 1:
                doc_upload = doc_paths[0]
                size_mb = doc_upload.stat().st_size / (1024 * 1024)
                msg = await _run_with_retry(
                    f"upload for {doc_upload.name}",
                    lambda: client.send_file(
                        entity,
                        str(doc_upload),
                        caption=caption,
                        parse_mode="html",
                        force_document=True,
                        attributes=[filename_attr_cls(doc_upload.name)],
                        part_size_kb=MTPROTO_PART_SIZE_KB,
                        link_preview=False,
                    ),
                )
                print(
                    f"Telegram MTProto send_file ok: {getattr(msg, 'id', None)} "
                    f"({doc_upload.name}, {size_mb:.2f} MB)"
                )
                return

            uploaded_media: list[tuple[Path, object, float]] = []
            for idx, doc_upload in enumerate(doc_paths):
                if idx > 0:
                    await asyncio.sleep(0.3)
                size_mb = doc_upload.stat().st_size / (1024 * 1024)
                mime = (
                    "application/vnd.android.package-archive"
                    if doc_upload.suffix.lower() == ".apk"
                    else "application/octet-stream"
                )

                async def _upload_one(p: Path = doc_upload, m: str = mime):
                    fh = await client.upload_file(
                        str(p),
                        part_size_kb=MTPROTO_PART_SIZE_KB,
                        file_name=p.name,
                    )
                    media_req = uploaded_doc_cls(
                        file=fh,
                        mime_type=m,
                        attributes=[filename_attr_cls(p.name)],
                        force_file=True,
                    )
                    uploaded = await client(upload_media_req_cls(peer=entity, media=media_req))
                    return get_input_media_fn(uploaded.document)

                input_doc = await _run_with_retry(f"upload for {doc_upload.name}", _upload_one)
                uploaded_media.append((doc_upload, input_doc, size_mb))

            plain_text, entities = parse_html_fn(caption)
            multi_media = []
            for idx, (_, input_doc, _) in enumerate(uploaded_media):
                is_last = idx == len(uploaded_media) - 1
                multi_media.append(
                    input_single_media_cls(
                        media=input_doc,
                        message=plain_text if is_last else "",
                        entities=(entities or None) if is_last else None,
                    )
                )

            result = await _run_with_retry(
                "SendMultiMediaRequest",
                lambda: client(send_multi_media_req_cls(peer=entity, multi_media=multi_media)),
            )
            names = ", ".join(f"{p.name} ({sz:.2f} MB)" for p, _, sz in uploaded_media)
            print(
                f"Telegram MTProto send_media_group ok: {_extract_update_message_ids(result)} "
                f"[{names}]"
            )
        finally:
            await client.disconnect()

    asyncio.run(_upload_all())


def main() -> int:
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    chat_id = os.environ.get("TELEGRAM_CHAT_ID", "").strip()
    if not token or not chat_id:
        print("Telegram secrets not configured; skipping notification.")
        return 0

    api_id = parse_api_id(os.environ.get("TELEGRAM_API_ID", ""))
    api_hash = os.environ.get("TELEGRAM_API_HASH", "").strip()
    force_mtproto = os.environ.get("TELEGRAM_FORCE_MTPROTO", "false").lower() in ("1", "true", "yes")

    repo = os.environ.get("GITHUB_REPOSITORY", "")
    ref_name = os.environ.get("GITHUB_REF_NAME", "main")
    ref_type = os.environ.get("GITHUB_REF_TYPE", "branch")
    sha = os.environ.get("GITHUB_SHA", "")[:7]
    run_id = os.environ.get("GITHUB_RUN_ID", "")
    before = os.environ.get("EVENT_BEFORE", "").strip()
    patched_apk_url = os.environ.get("PATCHED_APK_URL", "").strip()

    curated_md = (
        changelog.find_curated_release_notes(ref_name)
        if ref_type == "tag"
        else None
    )
    if curated_md:
        messages, short_caption = build_curated_telegram_messages(
            repo, ref_name, ref_type, sha, run_id, curated_md,
            patched_apk_url=patched_apk_url,
        )
    else:
        _, entries = changelog.collect_push_commits(before, ref_type)
        grouped = changelog.group_commits(entries)
        messages, short_caption = build_telegram_messages(
            repo, ref_name, ref_type, sha, run_id, grouped,
            patched_apk_url=patched_apk_url,
        )

    header, footer = _build_header_and_footer(
        repo, ref_name, ref_type, sha, run_id, patched_apk_url=patched_apk_url
    )
    compact_only = os.environ.get("COMPACT_CAPTION_ONLY", "false").lower() in ("1", "true", "yes")
    has_signed = os.environ.get("HAS_RELEASE_SIGNING", "false") == "true"
    skip_primary = os.environ.get("SKIP_PRIMARY_APK", "false").lower() == "true"
    extra_raw = os.environ.get("EXTRA_DOCUMENT_PATHS", "")
    docs_override_raw = os.environ.get("DOCUMENT_PATHS", "")
    docs = resolve_documents(
        has_signed,
        extra_raw=extra_raw,
        docs_override_raw=docs_override_raw,
        skip_primary=skip_primary,
    )
    if not docs:
        send_messages(token, chat_id, messages)
        return 0

    primary_default = RELEASE_APK if (has_signed and RELEASE_APK.is_file()) else DEBUG_APK
    primary_name = apk_naming.format_module_apk_name(
        apk_naming.resolve_module_version_from_env(),
        is_debug_signed=not has_signed,
    )
    with tempfile.TemporaryDirectory() as tmp:
        upload_paths: list[Path] = []
        items_meta: list[tuple[Path, bool, int]] = []
        for doc_src in docs:
            is_primary = (not skip_primary) and (not docs_override_raw.strip()) and doc_src == primary_default
            if is_primary:
                doc_upload = Path(tmp) / primary_name
                shutil.copy2(doc_src, doc_upload)
            else:
                doc_upload = doc_src
            upload_paths.append(doc_upload)
            items_meta.append((doc_upload, is_primary, doc_upload.stat().st_size))

        if not compact_only and len(messages) > 1:
            group_caption, _ = build_group_caption(
                short_caption, short_caption, header, footer, items_meta, compact_only=True
            )
            send_text_first = True
        else:
            group_caption, send_text_first = build_group_caption(
                messages[0],
                short_caption,
                header,
                footer,
                items_meta,
                compact_only=compact_only,
            )

        transport = select_upload_transport(
            [sz for _, _, sz in items_meta],
            api_id,
            api_hash,
            force_mtproto=force_mtproto,
        )

        if send_text_first:
            send_messages(token, chat_id, messages)

        if transport == "mtproto":
            assert api_id is not None
            send_documents_mtproto(token, api_id, api_hash, chat_id, upload_paths, group_caption)
        else:
            send_documents_bot_api(token, chat_id, upload_paths, group_caption)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
