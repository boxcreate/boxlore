"""Hermetic sender tests: no Firebase account and no real messages."""

import json
import os
import subprocess
import sys
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import manual_dispatch as sender


def args(*extra):
    parsed = sender.argument_parser().parse_args([
        "--title", "boxlore test", "--body", "First line\\nSecond line", "--type", "both", *extra,
    ])
    if parsed.dry_run == "false" and parsed.preview_only == "false":
        parsed.approval_digest = sender.plan_digest(sender.notification_plan(parsed))
    return parsed


class ManualDispatchTest(unittest.TestCase):
    def test_offline_preview_never_calls_transport(self):
        transport = Mock(side_effect=AssertionError("Preview must not send"))
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp) / "preview.json"
            result = sender.send_notification(args("--preview-only", "true", "--preview-output", str(output)), sender=transport)
            self.assertEqual(json.loads(output.read_text())["mode"], "offline-preview")
            self.assertFalse(result["sent"])
        transport.assert_not_called()

    def test_test_mode_rejects_both_production_audiences_before_transport(self):
        transport = Mock()
        for topic in ("all_users", "prod_users"):
            with self.subTest(topic=topic), self.assertRaisesRegex(ValueError, "only permits debug_users"):
                sender.send_notification(args("--test-mode", "true", "--target", topic), sender=transport)
        transport.assert_not_called()

    def test_debug_test_message_and_dry_run_use_exact_transport_settings(self):
        for dry_run in ("true", "false"):
            with self.subTest(dry_run=dry_run):
                transport = Mock(return_value="fake-message-id")
                result = sender.send_notification(args("--test-mode", "true", "--target", "debug_users", "--dry-run", dry_run), sender=transport)
                self.assertEqual(transport.call_args.args[0]["topic"], "debug_users")
                self.assertEqual(transport.call_args.args[0]["dry_run"], dry_run == "true")
                self.assertEqual(result["data"]["body"], "First line\nSecond line")

    def test_existing_manual_contract_retains_all_optional_keys(self):
        plan = sender.notification_plan(args("--route", "boxlore://podcast/123", "--image", "https://example.invalid/cover.png", "--sound", "silent", "--action-label", "Open show", "--show-action-in-push", "false", "--category", "TIP", "--collapse-key", "manual_tip"))
        self.assertEqual(plan["topic"], "all_users")
        self.assertEqual(plan["collapse_key"], "manual_tip")
        self.assertEqual(plan["data"]["action_label"], "Open show")
        self.assertEqual(plan["data"]["show_action_in_push"], "false")
        self.assertEqual(plan["data"]["category"], "TIP")
        self.assertEqual(plan["data"]["route"], "boxlore://podcast/123")
        self.assertIn("image", plan["data"])

    def test_style_is_optional_validated_and_sent_only_when_chosen(self):
        plain = sender.notification_plan(args())
        self.assertNotIn("style", plain["data"])
        for style in sender.STYLES:
            with self.subTest(style=style):
                self.assertEqual(style, sender.notification_plan(args("--style", style))["data"]["style"])
        with self.assertRaisesRegex(ValueError, "supported style"):
            sender.notification_plan(args("--style", "poll"))

    def test_queue_keys_are_optional_validated_and_sent_only_when_set(self):
        now = datetime(2026, 12, 10, tzinfo=timezone.utc)
        plain = sender.notification_plan(args(), now=now)
        self.assertFalse(set(sender.SCHEDULE_FIELDS + sender.POLL_FIELDS) & set(plain["data"]), "messages without the keys keep their payload and digest")
        # Digests reviewed before polls existed still approve the same messages.
        self.assertEqual("9d271d109426fe6b5bcc25273c4dca68b3dd50f35eac7432d93deacf756f30f0", sender.plan_digest(sender.notification_plan(args("--dry-run", "true"), now=now)))
        queued = args("--dry-run", "true", "--schedule", "winter:tip-1,2026-12-20T00:00:00Z,2027-01-10T00:00:00Z,2", "--style", "tip")
        self.assertEqual("94e36e08ca6d991cc02cf209f3f2ef6d2565797cc2ddea73b8014d24888587fd", sender.plan_digest(sender.notification_plan(queued, now=now)))
        keys = {"message_id": "winter:tip-1", "starts_at": "2026-12-20T00:00:00Z", "ends_at": "2027-01-10T00:00:00Z", "max_shows": "2"}
        flags = [part for field, value in keys.items() for part in ("--" + field.replace("_", "-"), value)]
        data = sender.notification_plan(args("--dry-run", "true", *flags), now=now)["data"]
        self.assertEqual(keys, {field: data[field] for field in sender.SCHEDULE_FIELDS})
        packed = sender.notification_plan(args("--dry-run", "true", "--schedule", ",".join(keys.values())), now=now)["data"]
        self.assertEqual(data, packed)
        only_id = sender.notification_plan(args("--dry-run", "true", "--type", "push", "--schedule", "winter:tip-1,,,"), now=now)["data"]
        self.assertEqual("winter:tip-1", only_id["message_id"])
        self.assertFalse({"starts_at", "ends_at", "max_shows"} & set(only_id))
        # The workflow passes it as one argument, so an id starting with a hyphen still parses.
        hyphen = sender.notification_plan(args("--dry-run", "true", "--type", "push", "--schedule=-winter,,,"), now=now)["data"]
        self.assertEqual("-winter", hyphen["message_id"])
        for extra, message in (
            (("--max-shows", "2"), "Add a message_id"),
            (("--message-id", "has space"), "message_id takes"),
            (("--message-id", "x" * 65), "message_id takes"),
            (("--message-id", "a", "--starts-at", "2026-12-20"), "UTC time"),
            (("--message-id", "a", "--starts-at", "2026-02-30T00:00:00Z"), "real date"),
            (("--message-id", "a", "--starts-at", "2026-12-20T00:00:00Z", "--ends-at", "2026-12-20T00:00:00Z"), "after starts_at"),
            (("--message-id", "a", "--ends-at", "2026-12-01T00:00:00Z"), "already passed"),
            (("--message-id", "a", "--ends-at", "2027-01-09T00:00:01Z"), "at most 30 days"),
            (("--message-id", "a", "--starts-at", "2026-12-20T00:00:00Z", "--ends-at", "2027-01-19T00:00:01Z"), "at most 30 days"),
            (("--message-id", "a", "--max-shows", "4"), "max_shows"),
            (("--message-id", "a", "--schedule", "b"), "set twice"),
            (("--schedule", "a,,,1,extra"), "schedule takes"),
            (("--type", "push", "--message-id", "a", "--max-shows", "2"), "only apply to in-app"),
        ):
            with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, message):
                sender.notification_plan(args("--dry-run", "true", *extra), now=now)

    def test_a_poll_is_in_app_only_with_its_ids_question_and_answers(self):
        now = datetime(2026, 12, 10, tzinfo=timezone.utc)
        packed = json.dumps({"message_id": "poll-1", "max_shows": 2, "survey_id": "0190-abc", "question_id": "q-1", "choices": [" Search ", "Friends"]})

        def poll(*extra, body="", title="How do you find new shows?"):
            return sender.argument_parser().parse_args(["--title", title, "--body", body, "--type", "poll", "--dry-run", "true", *extra])

        data = sender.notification_plan(poll("--schedule", packed, "--style", "tip"), now=now)["data"]
        self.assertEqual({
            "title": "How do you find new shows?", "type": "poll", "message_id": "poll-1", "max_shows": "2",
            "survey_id": "0190-abc", "question_id": "q-1", "choices": '["Search","Friends"]', "test_mode": "false",
        }, data, "Only the poll's keys go out: no style, sound, link, release keys or fallback type")
        flags = sender.notification_plan(poll("--message-id", "poll-1", "--max-shows", "2", "--survey-id", "0190-abc", "--question-id", "q-1", "--choices", '["Search","Friends"]'), now=now)["data"]
        self.assertEqual(data, flags)
        both = poll("--schedule", packed, "--choices", '["Search", "Friends "]')
        self.assertEqual(data, sender.notification_plan(both, now=now)["data"], "The same answers given twice agree")
        self.assertEqual("One line", sender.notification_plan(poll("--schedule", packed, body="One line"), now=now)["data"]["body"])
        self.assertEqual("debug_users", sender.notification_plan(poll("--schedule", packed, "--test-mode", "true", "--target", "debug_users"), now=now)["topic"])

        def with_keys(**change):
            return json.dumps({**json.loads(packed), **change})

        for extra, message in (
            (("--schedule", with_keys(message_id="", max_shows="")), "needs a message_id"),
            (("--schedule", with_keys(survey_id="")), "needs survey_id"),
            (("--schedule", with_keys(question_id="has space")), "question_id takes"),
            (("--schedule", with_keys(choices=["Only one"])), "2 to 5 answers"),
            (("--schedule", with_keys(choices=["1", "2", "3", "4", "5", "6"])), "2 to 5 answers"),
            (("--schedule", with_keys(choices=["Same", "Same "])), "must be different"),
            (("--schedule", with_keys(choices=["Fine", "x" * 61])), "1 to 60 characters"),
            (("--schedule", with_keys(choices=["Fine", "Two\nlines"])), "1 to 60 characters"),
            (("--schedule", with_keys(choices="Search, Friends")), "JSON array"),
            (("--schedule", with_keys(colour="red")), "doesn't take colour"),
            (("--schedule", "[1]"), "JSON object"),
            (("--schedule", packed, "--route", "boxlore://home"), "question and answers only"),
            (("--schedule", packed, "--release-alert", "true"), "question and answers only"),
            (("--schedule", packed, "--test-mode", "true"), "only permits debug_users"),
            (("--schedule", packed, "--choices", '["Search","Charts"]'), "choices is set twice"),
        ):
            with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, message):
                sender.notification_plan(poll(*extra), now=now)
        defaults = ((sender.FORM_DEFAULT_TITLE, ""), ("Fine", sender.FORM_DEFAULT_BODY))
        for title, body in (("x" * 71, ""), ("", ""), ("Fine", "x" * 121), ("Fine", "Two\\nlines"), *defaults):
            with self.subTest(title=title, body=body), self.assertRaisesRegex(ValueError, "question in the title|one line|line under the question"):
                sender.notification_plan(poll("--schedule", packed, title=title, body=body), now=now)
        with self.assertRaisesRegex(ValueError, "only apply to polls"):
            sender.notification_plan(args("--dry-run", "true", "--schedule", packed), now=now)

    def test_a_list_message_sends_only_salted_hashes_of_valid_ids_with_the_same_checks(self):
        now = datetime(2026, 12, 10, tzinfo=timezone.utc)
        salt = "AAECAwQFBgcICQoLDA0ODw"
        listed = "0190c3a4-7b1e-7cc2-9f43-6a1d2b3c4d5e"
        ids = [listed.upper()] + [f"0190c3a4-0000-7000-8000-{index:012d}" for index in range(1, 20)]

        def targeted(*extra, audience=None, **keys):
            packed = json.dumps({"message_id": "winter-tip", "targeted_type": "both", "audience_mode": "include", "audience": ids if audience is None else audience, **keys})
            return sender.argument_parser().parse_args(["--title", "A tip for you", "--body", "Try sleep timer", "--type", "targeted", "--dry-run", "true", "--schedule", packed, *extra])

        data = sender.notification_plan(targeted(audience_salt=salt), now=now)["data"]
        ordinary = sender.notification_plan(sender.argument_parser().parse_args(["--title", "A tip for you", "--body", "Try sleep timer", "--type", "both", "--dry-run", "true", "--message-id", "winter-tip"]), now=now)["data"]
        list_keys = {"targeted_type", "audience_mode", "audience_salt", "audience_hashes"}
        self.assertEqual({**ordinary, "type": "targeted"}, {key: value for key, value in data.items() if key not in list_keys}, "The rest is the ordinary message, never a fallback type")
        self.assertEqual(("both", "include", salt), (data["targeted_type"], data["audience_mode"], data["audience_salt"]))
        hashes = data["audience_hashes"].split(",")
        self.assertEqual(20, len(hashes))
        self.assertEqual(sorted(hashes), hashes, "Sorted, so the list's order says nothing")
        # The phone's entry for the same id (TargetedMessagesTest checks the same value), whatever the id's case.
        self.assertIn("VH9srzR1eDg", hashes)
        self.assertFalse(any(entry.split("-")[0] in json.dumps(data) for entry in ids), "No id goes out")
        repeated = sender.notification_plan(targeted(audience_salt=salt, audience=ids + [listed]), now=now)["data"]
        self.assertEqual(data, repeated, "Repeats count once")
        flags = sender.notification_plan(targeted("--audience", ",".join(ids), audience_salt=salt), now=now)["data"]
        self.assertEqual(data, flags, "The same list given twice agrees")

        fresh = sender.notification_plan(targeted(), now=now)["data"]["audience_salt"]
        self.assertEqual(22, len(fresh), "A preview or dry run gets a new 16-byte salt")
        self.assertNotEqual(fresh, sender.notification_plan(targeted(), now=now)["data"]["audience_salt"])
        test_list = targeted("--test-mode", "true", "--target", "test_users", audience=[listed], audience_salt=salt)
        self.assertEqual("VH9srzR1eDg", sender.notification_plan(test_list, now=now)["data"]["audience_hashes"])

        for change, message in (
            ({"audience": ids[:19]}, "at least 20"),
            ({"audience": ids[:19] + ["not-a-uuid"]}, "entry 20 isn't a PostHog distinct id"),
            ({"audience": []}, "audience"),
            ({"targeted_type": "poll"}, "in-app, push or both"),
            ({"targeted_type": ""}, "in-app, push or both"),
            ({"audience_mode": "everyone"}, "include or exclude"),
            ({"audience_salt": "short"}, "16 bytes"),
            ({"audience_salt": "AAECAwQFBgcICQoLDA0OD+"}, "16 bytes"),
            ({"message_id": ""}, "needs a message_id"),
            ({"starts_at": "2026-12-20T00:00:00Z", "targeted_type": "push"}, "only apply to in-app"),
            ({"choices": ["Search", "Friends"]}, "only apply to polls"),
        ):
            with self.subTest(change=change), self.assertRaisesRegex(ValueError, message):
                sender.notification_plan(targeted(**change), now=now)
        with self.assertRaisesRegex(ValueError, "Copy audience_salt"):
            sender.notification_plan(targeted("--dry-run", "false"), now=now)
        with self.assertRaisesRegex(ValueError, "only apply to type targeted"):
            sender.notification_plan(args("--dry-run", "true", "--audience-mode", "include"), now=now)
        with self.assertRaisesRegex(ValueError, "name fewer phones"):
            sender.notification_plan(targeted(audience=[f"0190c3a4-0000-7000-8000-{index:012d}" for index in range(150)]), now=now)

    def test_github_actions_never_sends_or_previews_a_delivery_list(self):
        transport = Mock()
        listed = args("--dry-run", "true", "--type", "targeted", "--target", "debug_users", "--test-mode", "true")
        with patch.dict(os.environ, {"GITHUB_ACTIONS": "true"}), self.assertRaisesRegex(ValueError, "never sent from GitHub Actions"):
            sender.send_notification(listed, sender=transport)
        transport.assert_not_called()

    def test_unicode_size_limit_counts_utf8_keys_and_values(self):
        arguments = args()
        arguments.body = "é" * 1100
        with self.assertRaisesRegex(ValueError, "Shorten the message"):
            sender.notification_plan(arguments)
        arguments.body = "x"
        base = sender.notification_plan(arguments)["payload_bytes"] - 1
        arguments.body = "x" * (2048 - base)
        self.assertEqual(sender.notification_plan(arguments)["payload_bytes"], 2048)
        arguments.body += "x"
        with self.assertRaises(ValueError):
            sender.notification_plan(arguments)

    def test_a_cards_plain_screen_goes_out_in_the_form_older_versions_open(self):
        script = Path(sender.__file__)
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp) / "preview.json"
            subprocess.run(
                [sys.executable, str(script), "--title", "t", "--body", "b", "--type", "in-app", "--route", "settings?page=account",
                 "--preview-only", "true", "--preview-output", str(output)],
                check=True, capture_output=True,
            )
            self.assertEqual(json.loads(output.read_text())["data"]["route"], "boxlore://settings?page=account")
        # A colon later in a plain screen (a Feedback source or prompt) is not a scheme. Notifications open
        # plain screens on every version; links with a scheme stay as written.
        source = "feedback?category=feature&source=wear:dec"
        prompt = "feedback?category=bug&prompt=Quick question: what broke?"
        for route, kind, expected in (
            ("library", "both", "boxlore://library"),
            (source, "both", "boxlore://" + source),
            (prompt, "in-app", "boxlore://" + prompt),
            ("podcast/123:4", "both", "boxlore://podcast/123:4"),
            ("library", "push", "library"),
            ("boxlore://library", "in-app", "boxlore://library"),
            ("boxcast://episode/1", "both", "boxcast://episode/1"),
            ("https://boxlore.in/", "both", "https://boxlore.in/"),
            ("", "both", ""),
        ):
            with self.subTest(route=route, kind=kind):
                data = sender.notification_plan(sender.openable_link(args("--type", kind, "--route", route)))["data"]
                self.assertEqual(data.get("route", ""), expected)

    def test_a_feedback_link_names_a_category_the_server_lists(self):
        for route, kind in (("feedback?category=playback&prompt=How%20is%20playback%3F", "both"), ("boxlore://feedback?category=general", "push")):
            with self.subTest(route=route), self.assertRaisesRegex(ValueError, "category"):
                sender.openable_link(args("--type", kind, "--route", route))
        self.assertEqual(sender.openable_link(args("--route", "feedback?category=audio&source=q1")).route, "boxlore://feedback?category=audio&source=q1")
        self.assertEqual(sender.openable_link(args("--type", "push", "--route", "feedback?prompt=Hi")).route, "feedback?prompt=Hi")

    def test_release_url_requires_release_alert_before_transport(self):
        transport = Mock()
        with self.assertRaisesRegex(ValueError, "Enable Release alert"):
            sender.send_notification(args("--release-url", "https://github.com/boxcreate/boxlore/releases/latest"), sender=transport)
        transport.assert_not_called()
        plan = sender.notification_plan(args("--release-url", "https://github.com/boxcreate/boxlore/releases/latest", "--release-alert", "true", "--target", "direct_users"))
        self.assertEqual("https://github.com/boxcreate/boxlore/releases/latest", plan["data"]["release_url"])

    def test_invalid_controls_fail_closed(self):
        for field, value in (("dry_run", "TRUE"), ("test_mode", "yes"), ("show_action_in_push", "maybe"), ("type", "popup"), ("target", "unknown"), ("sound", "loud"), ("title", " ")):
            with self.subTest(field=field), self.assertRaises(ValueError):
                arguments = args()
                setattr(arguments, field, value)
                sender.notification_plan(arguments)

    def test_firebase_adapter_preserves_dry_run_and_legacy_payload(self):
        # Fake the SDK boundary as well as the higher-level transport: no provider I/O.
        firebase = Mock()
        credentials, messaging = Mock(), Mock()
        firebase.credentials, firebase.messaging = credentials, messaging
        messaging.send.return_value = "fake-provider-id"
        modules = {"firebase_admin": firebase, "firebase_admin.credentials": credentials, "firebase_admin.messaging": messaging}
        arguments = args("--dry-run", "true", "--collapse-key", "test_release")
        with patch.dict(sys.modules, modules), patch.dict(os.environ, {"FIREBASE_CREDENTIALS": '{"project_id":"offline-test"}'}):
            result = sender.send_notification(arguments)
        self.assertEqual(result["response"], "fake-provider-id")
        self.assertTrue(messaging.send.call_args.kwargs["dry_run"])
        self.assertEqual(messaging.Message.call_args.kwargs["data"]["type"], "both")
        self.assertEqual(messaging.Message.call_args.kwargs["topic"], "all_users")
        messaging.AndroidConfig.assert_called_once_with(collapse_key="test_release")


if __name__ == "__main__":
    unittest.main()
