# TeleVip Next

<p>
  <img src="https://img.shields.io/badge/Platform-Android%2010%2B-green" alt="Android 10+">
  <img src="https://img.shields.io/badge/Framework-LSPosed%20%2F%20Modern%20Xposed%20API%20101%2B-blue" alt="LSPosed / Modern Xposed API 101+">
  <img src="https://img.shields.io/badge/Package-com.magiii.televipnext-blueviolet" alt="Package">
  <img src="https://img.shields.io/badge/License-GPL--3.0-orange" alt="GPL-3.0">
</p>

Take full control of Telegram — more privacy, AI tools, cleaner menus, fewer limits. Free and open-source.

---

## ✨ Features

### 🔒 Privacy, Stealth & Ghost Mode
- **Hide "Seen" Status** independently for Private Chats and Channels/Groups, with per-chat Ghost Policy overrides & Read-Until-Here watermarking
- **Mark Read After Send**
- **Hide "Typing..." Indicator** (text & media upload states)
- **Hide Story View Status**
- **Hide Phone Number** (`Off` / `Hide` / `Spoiler`) across Settings & Profile UI
- **Hide Online Status** (stay offline while showing real server Last Seen on profiles)
- **Hidden Chats Vault** — lock secret/private chats behind PBKDF2 PIN + Biometric auth, Decoy PIN support, stealth settings hide, background auto-lock, and `FLAG_SECURE` window protection
- **Privacy Shield & Clean Links** — block client analytics/call debug telemetry & draft link previews, strip tracking query parameters (`Clean Links`), and expand short URLs safely with punycode, redirect-scheme, and private-IP SSRF protection

### 🤖 AI Platform & Smart Translation
- **Multi-Protocol AI Core** — unified provider vault supporting `OpenAI Responses`, `OpenAI Chat Completions` (OpenRouter, DeepSeek, Groq, Ollama, etc.), `Anthropic Messages`, and `Gemini Native`, with AndroidKeyStore API key encryption, model capability discovery, streaming responses, stop/retry controls, presets, and fail-closed Secret/Hidden Chat guards (permitting verified local endpoints)
- **Chat AI & Action Registry** — thread summarization, context-aware prompts, voice transcription (Whisper/STT) & audio clean-up, OCR/vision prompts, and user-customizable AI actions + MCP / web search tool connectors
- **Third-Party Translator Provider** — translate incoming and outgoing (`Quick Compose Translate`) messages via Google, Bing, Yandex, DeepL, or configured AI models with whole-chat translate unlock, undo pill, and automatic fallback

### 💬 Messages, Filters & Automation
- **Clean Core Unified Menu Hub** — modular 2-column chat overflow & message context menu hub (`ChatHubSheet` / `MessageMenuHooks`) with quick bookmarks, pinned slots, message inspector, and chat history exporter
- **Message Filters & Shadow Ban** — filter by keywords, regex, or message types (`Compact` / `Blur` / `Hide` modes), shadow-ban senders or forwarded sources, per-chat whitelists, live filter test sandbox, and file/URL/JSON import & export
- **Show Deleted Messages & Centralized Vault** — independent per-account SQLite vault unifying deleted messages, edit history diffing, private chat notes, and optional deleted media snapshots with remote wipe guard, customizable badges, exclusions, auto-cleanup, and `.zip` / `.json` Vault Backup & Restore
- **Forward Pro & Auto-Split** — strip copy/forward attribution (`Forward No Quote` / `Plain Text`), automatic long-message splitting, send confirmation guards, and **Show Message ID** alongside timestamps
- **Smart Automation** — rule-based **Auto-Reply**, **Auto-Forward**, **Notification Guard**, and **Special Contacts** live change alerts
- **Auto-Reveal Spoilers** — view spoiler-masked messages, captions, photos, videos, and notifications like normal messages while keeping View-Once/Stars media, Hide Phone spoilers, and 18+ filters intact
- **Local Unlimited Pinned Chats** & local folder tab ordering

### ⚡ Connections & Speed
- **Download Speed Boost** (`Off` / `Fast` / `Ultra`) & **Upload Speed Boost**
- **MTProto Proxy Scraper & VPN Guard** — one-tap proxy fetching from `@ProxyMTProto` or custom sources, exponential retry backoff, dead proxy cleanup, and VPN restore awareness
  *(Features natively built into your client are detected automatically; double-tap disabled rows in TeleVip Next Settings to jump straight to the client's native option, or override them under **Credits → Experimental**)*

### 📸 Media & Stories
- **Disable Stories** & **Save Protected Stories**
- **Show Media File Size** across photos, videos, albums, self-destruct media, documents, voice, and stickers
- **Save Secret / Self-Destructing Media**, **Prevent Media Deletion**, and **Voice-to-Music Saving**

### 🎨 Design Studio, UI & Localization
- **Design Studio & Custom Themes** — switch between `Clean`, `Liquid Glass`, and `Neon Aurora`, import/export custom theme packs, tune **Liquid Glass** (Android 13+, Telegram 13.2.2+), and toggle seasonal Atmosphere visuals
- **Categorized Settings & Instant Search** — categorized tabs, Quick Setup Presets (`Quiet & Clean`, `Privacy Fortress`), search history/category chips, live restart-required banner, and **Safe Mode** crash recovery
- **Chat UX & Profile Enhancements** — configurable bottom bar tabs, mutual contact badges, hide ads/promo banners/proxy sponsors/new-chat button, timestamps with seconds, **Show ID & DC + estimated account creation date**, unrounded counters, custom calendar (`Gregorian` / `Hijri` / `Jalali`), and **42 languages** with RTL support

### 🛠️ System & Diagnostics
- **Settings Backup & Restore** — JSON export/import (`Merge` or `Reset & Apply`)
- **Privacy-Safe Bug Reporting** — sanitized diagnostic ring buffer & crash breadcrumbs submitted directly from **Credits → Report Bug**
- **Remove Content Saving Restrictions**, **Local Telegram Premium**, **Hide App Update Prompts**, **Disable App Logging**, and **Fix TL Scheme Parse Errors**

---

## 📱 Supported Clients (26)

### Official Telegram (3)

| Client | Package | Tested |
|---|---|---|
| **Telegram** | `org.telegram.messenger` | Up to `v13.4.6` |
| **Telegram** `Web` | `org.telegram.messenger.web` | Up to `v13.4.6` |
| **Telegram** `Beta` | `org.telegram.messenger.beta` | Up to `v13.4.5` |

### Third-Party Clients (23)

| Client | Package | Tested |
|---|---|---|
| **AyuGram** | `com.radolyn.ayugram` | Up to `v13.2.2` |
| **Cherrygram** | `uz.unnarsx.cherrygram` | Up to `v13.2.2` |
| **entinyGram** | `ua.entaytion.entinygram` | Up to `v13.4.0` |
| **exteraGram** | `com.exteragram.messenger` | Up to `v13.2.2` |
| **Forkgram** | `org.forkgram.messenger` | Up to `v13.2.3.0` |
| **Forkgram** `Beta` | `org.forkclient.messenger.beta` | Up to `v13.4.7.0` |
| **Forkgram Classic** | `org.forkgram.classic` | Up to `v13.3.1.0` |
| **iMe** | `com.iMe.android` | Up to `v13.2.2` |
| **iMe** `Web` | `com.iMe.android.web` | Up to `v13.2.2` |
| **Mercurygram** | `it.belloworld.mercurygram` | Up to `v13.4.3.0.2` |
| **Momogram** | `momo.gram` | Up to `v13.2.2-2` |
| **Nagram** | `xyz.nextalone.nagram` | Up to `v13.2.2` |
| **Nagram X** | `nu.gpu.nagram` | Up to `v13.4.4` |
| **Nagram X Fork** | `fork.risin42.nagramx` | Up to `v13.4.4` |
| **Nagram X Turbo** | `xyz.nextalone.nagram.turbo` | Up to `v13.2.2` |
| **Nagram X Turbo** `Alt` | `nu.gpu.nagram.turbo` | Up to `v13.2.2` |
| **Nekogram** | `tw.nekomimi.nekogram` | Up to `v13.4.4` |
| **Nicegram** | `app.nicegram` | Up to `v1.66.1` |
| **NXGram** | `org.nxgram.messenger` | Up to `v13.2.2` |
| **Plus Messenger** | `org.telegram.plus` | Up to `v13.4.3.0` |
| **Telegraph** | `ir.ilmili.telegraph` | Up to `v13.4.6.0` |
| **Turrit** | `org.telegram.group` | Up to `v1.9.0.5.0` |
| **XPlus** | `com.xplus.messenger` | Up to `v13.3.2` |

> Note: Dynamic DEX mapping and R8 signature adaptation keep all 26 official and third-party clients working across obfuscated Telegram updates.

---

## 📦 Installation

1. Install **LSPosed / Vector** supporting **Modern Xposed API 101+** on **Android 10+ (API 29+)**.
2. Install **TeleVip Next** (`com.magiii.televipnext`).
   - *If you previously used legacy `com.my.televip`, uninstall it first to avoid duplicate hooks.*
3. Open **LSPosed Manager** → **Modules** → enable **TeleVip Next**.
4. Select your Telegram client(s) in the module scope and force-stop/relaunch Telegram.
5. Open Telegram **Settings** to access **TeleVip Next** settings.

---

## 🛠️ Architecture & Building

- **Target Requirements:** JDK 17, Android 10+ (`minSdk 29`), Modern Xposed API 101+ (`libxposed` 102)
- **Hook Architecture:** Unified lock-free dispatchers (`OutgoingRpcPipeline`, `SendMessagePipeline`, `NotificationsPipeline`, `MessageBubblePipeline`) backed by compile-time compacted & `en.json`-deduplicated assets (`BundledJsonAssets`)
- **Build & Test:**
  ```bash
  ./gradlew testDebugUnitTest assembleRelease
  ```

---

## 📢 Community & Updates

- Telegram Channel: https://t.me/televipnext
- Bug Report Bot: https://t.me/televipnext_bot
- Source Code: https://github.com/doandat943/TeleVip-Next-LSPosed

---

## ⚠️ Disclaimer

This module is provided for educational purposes only. Modifying client behavior may violate Telegram's Terms of Service. Use at your own risk.

---

## 📄 License

Licensed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](./LICENSE).

## 🙏 Credits

- Built upon [TeleVip-LSPosed](https://github.com/mustafa1dev/TeleVip-LSPosed) by [**@mustafa1dev**](https://github.com/mustafa1dev).
- Developed & maintained by [**@doandat943**](https://github.com/doandat943).
- **Contributors & Translations:**
  - [**しらたま (@imshiratama)**](https://github.com/imshiratama) — Contributor (PR [#4](https://github.com/doandat943/TeleVip-Next-LSPosed/pull/4))
  - [**@riolove1**](https://github.com/riolove1) — Japanese (`日本語`) localization
  - [**@ronaldiputra09**](https://github.com/ronaldiputra09) — Indonesian (`Bahasa Indonesia`) localization
- **Special Thanks:**
  - **小囡囡** — Ideas
  - **CarlosR7** — Tester
  - **Crowdboy Web** — Helper
