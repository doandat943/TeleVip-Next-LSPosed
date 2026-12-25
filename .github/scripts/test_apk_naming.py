#!/usr/bin/env python3
"""Unit tests for unified TeleVip Next APK filename generation."""

from __future__ import annotations

import os
import re
import subprocess
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import apk_naming

SCRIPT_PATH = Path(__file__).resolve().parent / "apk_naming.py"
TG_WEB_APK = Path("/tmp/tg_web_orig.apk")


class ApkNamingTests(unittest.TestCase):
    def test_sanitize_token_and_normalize_v_tag(self) -> None:
        self.assertEqual("Plus-Messenger", apk_naming.sanitize_token("  Plus   Messenger  "))
        self.assertEqual("Telegram-Next", apk_naming.sanitize_token("Telegram / Next!"))
        self.assertEqual("v13.4.6", apk_naming.normalize_v_tag("13.4.6"))
        self.assertEqual("v13.4.6", apk_naming.normalize_v_tag("V13.4.6 (74219)"))
        self.assertEqual("v13.4.7.0", apk_naming.normalize_v_tag("v13.4.7.0"))
        self.assertEqual("", apk_naming.normalize_v_tag("   "))

    def test_read_module_version_from_gradle(self) -> None:
        vcode, vname = apk_naming.read_module_version(Path("app/build.gradle"))
        self.assertTrue(vcode.isdigit())
        self.assertRegex(vname, r"^\d+\.\d+\.\d+")

    def test_resolve_module_version_token_modes(self) -> None:
        self.assertEqual(
            "v1.5.2",
            apk_naming.resolve_module_version_token("1.5.2", ref_type="tag", ref_name="v1.5.2"),
        )
        self.assertEqual(
            "v1.5.2",
            apk_naming.resolve_module_version_token("1.5.2", is_exact_clean_tag=True),
        )
        self.assertEqual(
            "v1.5.2-dev-a1b2c3d",
            apk_naming.resolve_module_version_token(
                "1.5.2",
                ref_type="branch",
                ref_name="main",
                commit_sha="a1b2c3d99999",
                commit_date="20261223",
                is_exact_clean_tag=False,
            ),
        )
        self.assertEqual(
            "v1.5.2-dev-20261223",
            apk_naming.resolve_module_version_token(
                "1.5.2",
                ref_type="branch",
                ref_name="main",
                commit_sha="",
                commit_date="20261223",
            ),
        )

    def test_parse_aapt2_badging_variants(self) -> None:
        tg_out = (
            "package: name='org.telegram.messenger.web' versionCode='74219' versionName='13.4.6'\n"
            "application-label:'Telegram'\n"
        )
        self.assertEqual(("Telegram", "v13.4.6"), apk_naming.parse_aapt2_badging(tg_out))

        cherry_out = (
            "package: name='uz.unnarsx.cherrygram' versionCode='74219' versionName='13.4.6'\n"
            "application-label:'Cherrygram'\n"
        )
        self.assertEqual(("Cherrygram", "v13.4.6"), apk_naming.parse_aapt2_badging(cherry_out))

        fork_out = (
            "package: name='org.forkgram.messenger' versionCode='74220' versionName='13.4.7.0 (74220)'\n"
            "application-label-en:'Forkgram'\n"
        )
        self.assertEqual(("Forkgram", "v13.4.7.0"), apk_naming.parse_aapt2_badging(fork_out))

        plus_out = (
            "package: name='org.telegram.plus' versionCode='74219' versionName='13.4.6.1'\n"
            "application-label:'Plus Messenger'\n"
        )
        self.assertEqual(("Plus-Messenger", "v13.4.6.1"), apk_naming.parse_aapt2_badging(plus_out))

        missing_label = "package: name='org.example.tg' versionCode='1' versionName='1.0.0'\n"
        self.assertEqual(("Telegram", "v1.0.0"), apk_naming.parse_aapt2_badging(missing_label))

    def test_format_module_and_patched_apk_names(self) -> None:
        rel_ver = "v1.5.2"
        dev_ver = "v1.5.2-dev-a1b2c3d"

        self.assertEqual("TeleVip-Next-v1.5.2.apk", apk_naming.format_module_apk_name(rel_ver))
        module_dev_name = apk_naming.format_module_apk_name(dev_ver)
        self.assertEqual("TeleVip-Next-v1.5.2-dev-a1b2c3d.apk", module_dev_name)
        self.assertLessEqual(len(module_dev_name), 60)
        self.assertEqual(
            "TeleVip-Next-v1.5.2-dev-a1b2c3d-debug.apk",
            apk_naming.format_module_apk_name(dev_ver, is_debug_signed=True),
        )

        self.assertEqual(
            "Telegram-v13.4.6+TeleVip-Next-v1.5.2.apk",
            apk_naming.format_patched_apk_name("Telegram", "v13.4.6", rel_ver, "universal"),
        )
        patched_dev_name = apk_naming.format_patched_apk_name("Telegram", "v13.4.6", dev_ver, "universal")
        self.assertEqual("Telegram-v13.4.6+TeleVip-Next-v1.5.2-dev-a1b2c3d.apk", patched_dev_name)
        self.assertLessEqual(len(patched_dev_name), 60)
        self.assertEqual(
            "Cherrygram-v13.4.6+TeleVip-Next-v1.5.2-arm64-v8a.apk",
            apk_naming.format_patched_apk_name("Telegram", "v13.4.6", rel_ver, "arm64-v8a", client_override="Cherrygram"),
        )
        self.assertEqual(
            "Cherrygram-v13.4.6+TeleVip-Next-v1.5.2-dev-a1b2c3d-arm64-v8a-debug.apk",
            apk_naming.format_patched_apk_name(
                "Cherrygram", "13.4.6", dev_ver, "arm64-v8a", is_debug_signed=True
            ),
        )
        self.assertEqual(
            "Telegram+TeleVip-Next-v1.5.2.apk",
            apk_naming.format_patched_apk_name("Telegram", "", rel_ver, "universal"),
        )

    @unittest.skipUnless(TG_WEB_APK.is_file(), "/tmp/tg_web_orig.apk not present")
    def test_cli_end_to_end_against_real_telegram_web_apk(self) -> None:
        env_rel = os.environ.copy()
        env_rel["GITHUB_ACTIONS"] = "true"
        env_rel["GITHUB_REF_TYPE"] = "tag"
        env_rel["GITHUB_REF_NAME"] = "v1.5.2"
        env_rel["GITHUB_SHA"] = "a1b2c3d4e5f6"
        res_rel = subprocess.run(
            [sys.executable, str(SCRIPT_PATH), "patched-name", "--apk", str(TG_WEB_APK), "--abi", "universal"],
            env=env_rel,
            capture_output=True,
            text=True,
            check=True,
        )
        self.assertEqual("Telegram-v13.4.6+TeleVip-Next-v1.5.2.apk", res_rel.stdout.strip())

        env_dev = os.environ.copy()
        env_dev["GITHUB_ACTIONS"] = "true"
        env_dev["GITHUB_REF_TYPE"] = "branch"
        env_dev["GITHUB_REF_NAME"] = "main"
        env_dev["GITHUB_SHA"] = "a1b2c3d4e5f6"
        res_dev = subprocess.run(
            [sys.executable, str(SCRIPT_PATH), "patched-name", "--apk", str(TG_WEB_APK), "--abi", "universal"],
            env=env_dev,
            capture_output=True,
            text=True,
            check=True,
        )
        self.assertRegex(
            res_dev.stdout.strip(),
            r"^Telegram-v13\.4\.6\+TeleVip-Next-v\d+\.\d+\.\d+-dev-a1b2c3d\.apk$",
        )


if __name__ == "__main__":
    unittest.main()
