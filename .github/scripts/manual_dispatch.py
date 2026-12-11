"""Preview, validate or send a legacy-compatible manual announcement, one-tap poll or delivery-list message.

Preview mode has no Firebase dependency. Test mode only accepts debug_users or test_users;
it never silently redirects a request intended for a production audience.
"""

import argparse
import base64
import hashlib
import json
import os
import re
import secrets
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import urlparse

TOPIC_PAYLOAD_LIMIT = 2048  # FCM counts UTF-8 data keys and values for topics.
AUDIENCES = ("all_users", "debug_users", "prod_users", "test_users", "direct_users")
# The optional in-app message type. Blank leaves it to the category; builds that predate it ignore it.
STYLES = ("question", "tip", "important", "update", "general")
# Optional in-app queue keys. Each is sent only when set, so other messages keep their payload and digest.
SCHEDULE_FIELDS = ("message_id", "starts_at", "ends_at", "max_shows")
# A one-tap poll's keys (type "poll"): the PostHog API survey, its question and the answers to offer.
POLL_FIELDS = ("survey_id", "question_id", "choices")
POLL_QUESTION_MAX = 70
POLL_CHOICE_MAX = 60
POLL_BODY_MAX = 120
POLL_CHOICES = range(2, 6)
# The manual form's title and message defaults (send-notification.yml): never a poll's question or line.
FORM_DEFAULT_TITLE = "boxlore Update"
FORM_DEFAULT_BODY = "Check out the new features!"
# A delivery-list message (type "targeted"): an ordinary message for the phones on a list (include) or
# for every phone but those (exclude). Phones are named by PostHog distinct id; only salted hashes go out.
TARGETED_FIELDS = ("targeted_type", "audience_mode", "audience", "audience_salt")
TARGETED_TYPES = ("in-app", "push", "both")
AUDIENCE_MODES = ("include", "exclude")
AUDIENCE_MIN = 20  # Smaller lists only in test mode, so one phone is never singled out by accident.
AUDIENCE_HASH_PREFIX = "boxlore-msg-v1|"
AUDIENCE_HASH_BYTES = 8
AUDIENCE_SALT_BYTES = 16
DISTINCT_ID = re.compile(r"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
MESSAGE_TYPES = ("push", "in-app", "both", "poll", "targeted")
MESSAGE_ID = re.compile(r"[A-Za-z0-9._:-]{1,64}")
INSTANT = re.compile(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z")
MAX_WINDOW = timedelta(days=30)
# A link's own scheme (https:, boxlore:). A colon after the screen's name, as in feedback?source=wear:dec, is not one.
LINK_SCHEME = re.compile(r"[A-Za-z][A-Za-z0-9+.-]*:")


def boolean(value, field):
    if value not in ("true", "false"):
        raise ValueError(f"{field} must be true or false")
    return value == "true"


def instant(value, field):
    if not INSTANT.fullmatch(value):
        raise ValueError(f"{field} must be a UTC time like 2026-12-20T00:00:00Z")
    try:
        return datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
    except ValueError:
        raise ValueError(f"{field} must be a real date and time") from None


def schedule_input(args):
    """The packed --schedule input, trimmed."""
    return str(getattr(args, "schedule", "") or "").strip()


# Fields that keep a JSON list as a list.
LIST_FIELDS = ("choices", "audience")


def packed_values(args):
    """--schedule as "message_id,starts_at,ends_at,max_shows", or as a JSON object with those keys and a poll's or a list's."""
    packed = schedule_input(args)
    if not packed:
        return {}
    if packed[0] in "{[":
        try:
            values = json.loads(packed)
        except json.JSONDecodeError:
            raise ValueError("schedule must be message_id,starts_at,ends_at,max_shows or a JSON object") from None
        if not isinstance(values, dict):
            raise ValueError("schedule must be message_id,starts_at,ends_at,max_shows or a JSON object")
        unknown = sorted(set(values) - set(SCHEDULE_FIELDS + POLL_FIELDS + TARGETED_FIELDS))
        if unknown:
            raise ValueError(f"schedule doesn't take {', '.join(unknown)}")
        return {field: value if field in LIST_FIELDS else str(value).strip() for field, value in values.items() if value not in (None, "")}
    parts = [part.strip() for part in packed.split(",")]
    if len(parts) > len(SCHEDULE_FIELDS):
        raise ValueError("schedule takes message_id,starts_at,ends_at,max_shows")
    return dict(zip(SCHEDULE_FIELDS, parts))


def same_value(field, first, second):
    """Whether two spellings of [field] say the same thing: answers and lists compare as such, not as text."""
    if field == "choices":
        return poll_choices(first) == poll_choices(second)
    if field == "audience":
        return audience_ids(first, test_mode=True) == audience_ids(second, test_mode=True)
    return first == second


def merged_values(args, fields):
    """[fields] from their own flags, filled in from --schedule; the same field set twice must agree."""
    values = {field: str(getattr(args, field, "") or "").strip() for field in fields}
    for field, value in packed_values(args).items():
        if field not in fields or value in ("", []):
            continue
        if values[field] and not same_value(field, values[field], value):
            raise ValueError(f"{field} is set twice with different values")
        values[field] = values[field] or value
    return values


def schedule_values(args):
    """The four queue keys from their own flags, or from --schedule."""
    return merged_values(args, SCHEDULE_FIELDS)


def schedule_data(args, message_type, now):
    """Validated queue keys to add to the message, only those that are set. message_id is never made up."""
    values = schedule_values(args)
    data = {field: value for field, value in values.items() if value}
    if not data:
        return data
    if "message_id" not in data:
        raise ValueError("Add a message_id to use starts_at, ends_at or max_shows")
    if not MESSAGE_ID.fullmatch(data["message_id"]):
        raise ValueError("message_id takes 1 to 64 letters, digits, dots, underscores, colons or hyphens")
    if message_type == "push" and len(data) > 1:
        raise ValueError("starts_at, ends_at and max_shows only apply to in-app messages")
    starts = instant(data["starts_at"], "starts_at") if "starts_at" in data else None
    if "ends_at" in data:
        ends = instant(data["ends_at"], "ends_at")
        if starts and ends <= starts:
            raise ValueError("ends_at must be after starts_at")
        if ends <= now:
            raise ValueError("ends_at has already passed")
        if ends > (starts or now) + MAX_WINDOW:
            raise ValueError("ends_at must be at most 30 days after starts_at, or after now when starts_at is blank")
    if "max_shows" in data and data["max_shows"] not in ("1", "2", "3"):
        raise ValueError("max_shows must be 1, 2 or 3")
    return data


def poll_choices(value):
    """2 to 5 different answers, each one line of up to POLL_CHOICE_MAX characters, from a list or a JSON array."""
    if isinstance(value, str):
        try:
            value = json.loads(value)
        except json.JSONDecodeError:
            raise ValueError('choices must be a JSON array of answers, like ["Search","Friends"]') from None
    if not isinstance(value, list) or not all(isinstance(choice, str) for choice in value):
        raise ValueError('choices must be a JSON array of answers, like ["Search","Friends"]')
    choices = [choice.strip() for choice in value]
    if len(choices) not in POLL_CHOICES:
        raise ValueError("A poll offers 2 to 5 answers")
    if any(not choice or "\n" in choice or len(choice) > POLL_CHOICE_MAX for choice in choices):
        raise ValueError(f"Each answer is one line of 1 to {POLL_CHOICE_MAX} characters")
    if len(set(choices)) != len(choices):
        raise ValueError("Each answer must be different")
    return choices


def poll_data(args, test_mode, now):
    """A poll's payload: in-app only, no style, link or release keys, and never a fallback type."""
    values = merged_values(args, POLL_FIELDS)
    if not all(values[field] for field in POLL_FIELDS):
        raise ValueError("A poll needs survey_id, question_id and choices")
    for field in ("survey_id", "question_id"):
        if not MESSAGE_ID.fullmatch(values[field]):
            raise ValueError(f"{field} takes 1 to 64 letters, digits, dots, underscores, colons or hyphens")
    question = args.title.strip()
    if not question or len(question) > POLL_QUESTION_MAX or question == FORM_DEFAULT_TITLE:
        raise ValueError(f"Put the poll's question in the title, up to {POLL_QUESTION_MAX} characters")
    body = args.body.strip()
    if body == FORM_DEFAULT_BODY:
        raise ValueError("Clear the form's default message, or put one short line under the question")
    if "\\n" in body or "\n" in body or len(body) > POLL_BODY_MAX:
        raise ValueError(f"The line under the question is one line of up to {POLL_BODY_MAX} characters, or blank")
    if any(getattr(args, field, "") for field in ("route", "image", "release_url")) or "true" in (getattr(args, "release_alert", "false"), getattr(args, "include_play", "false")):
        raise ValueError("A poll takes a question and answers only: clear route, image and the release fields")
    schedule = schedule_data(args, "poll", now)
    if "message_id" not in schedule:
        raise ValueError("A poll needs a message_id")
    data = {"title": question, "type": "poll", **schedule, "survey_id": values["survey_id"], "question_id": values["question_id"]}
    data["choices"] = json.dumps(poll_choices(values["choices"]), ensure_ascii=False, separators=(",", ":"))
    if body:
        data["body"] = body
    data["test_mode"] = str(test_mode).lower()
    return data


def audience_ids(value, test_mode):
    """The list's PostHog distinct ids, lowercased and without repeats, from a JSON array or a comma or line list.

    Errors name an entry by position, never by value, so a run log never shows an id.
    """
    if isinstance(value, str):
        text = value.strip()
        if text.startswith("["):
            try:
                value = json.loads(text)
            except json.JSONDecodeError:
                raise ValueError("audience must be a JSON array of PostHog distinct ids, or ids separated by commas") from None
        else:
            value = [part for part in re.split(r"[,\s]+", text) if part]
    if not isinstance(value, list) or not all(isinstance(entry, str) for entry in value):
        raise ValueError("audience must be a JSON array of PostHog distinct ids, or ids separated by commas")
    ids = []
    for position, entry in enumerate(value, start=1):
        if not DISTINCT_ID.fullmatch(entry.strip()):
            raise ValueError(f"audience entry {position} isn't a PostHog distinct id (a UUID)")
        if entry.strip().lower() not in ids:
            ids.append(entry.strip().lower())
    if not ids:
        raise ValueError("audience needs at least one PostHog distinct id")
    if len(ids) < AUDIENCE_MIN and not test_mode:
        raise ValueError(f"A list names at least {AUDIENCE_MIN} different phones; smaller lists are for test mode only")
    return ids


def audience_hash(message_id, salt, distinct_id):
    """A phone's list entry: unpadded base64url of the first 8 bytes of SHA-256 over the versioned, salted id."""
    digest = hashlib.sha256(f"{AUDIENCE_HASH_PREFIX}{message_id}|{salt}|{distinct_id.lower()}".encode("utf-8")).digest()
    return unpadded_base64url(digest[:AUDIENCE_HASH_BYTES])


def unpadded_base64url(raw):
    return base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")


def audience_salt(value, sending):
    """The given salt (16 bytes, unpadded base64url), or a new one for a preview or dry run.

    A real send must reuse the reviewed preview's salt, or its approval digest can never match.
    """
    if not value:
        if sending:
            raise ValueError("Copy audience_salt from the reviewed preview into schedule before sending")
        return unpadded_base64url(secrets.token_bytes(AUDIENCE_SALT_BYTES))
    if not re.fullmatch(r"[A-Za-z0-9_-]{22}", value) or len(base64.urlsafe_b64decode(value + "==")) != AUDIENCE_SALT_BYTES:
        raise ValueError("audience_salt must be 16 bytes in unpadded base64url (22 characters)")
    return value


def targeted_data(args, test_mode, now):
    """A delivery-list message: the ordinary message of targeted_type with type "targeted", never a fallback type.

    Only salted hashes of the ids go out, sorted so the list's order says nothing.
    """
    values = merged_values(args, TARGETED_FIELDS)
    if values["targeted_type"] not in TARGETED_TYPES:
        raise ValueError("targeted_type must be in-app, push or both (polls aren't sent to lists)")
    if values["audience_mode"] not in AUDIENCE_MODES:
        raise ValueError("audience_mode must be include or exclude")
    ids = audience_ids(values["audience"] or [], test_mode)
    data = ordinary_data(args, values["targeted_type"], test_mode, now)
    if "message_id" not in data:
        raise ValueError("A list message needs a message_id")
    sending = not boolean(getattr(args, "dry_run", "false"), "dry_run") and not boolean(getattr(args, "preview_only", "false"), "preview_only")
    salt = audience_salt(values["audience_salt"], sending)
    data["type"] = "targeted"
    data["targeted_type"] = values["targeted_type"]
    data["audience_mode"] = values["audience_mode"]
    data["audience_salt"] = salt
    data["audience_hashes"] = ",".join(sorted(audience_hash(data["message_id"], salt, distinct_id) for distinct_id in ids))
    return data


def notification_plan(args, now=None):
    """Pure validation and payload construction, shared by previews and sends."""
    topic = getattr(args, "target", "all_users")
    if topic not in AUDIENCES:
        raise ValueError("Choose a supported announcement audience")
    test_mode = boolean(getattr(args, "test_mode", "false"), "test_mode")
    if test_mode and topic not in ("debug_users", "test_users"):
        raise ValueError("Test mode only permits debug_users or test_users. Change the target before retrying.")
    if args.type not in MESSAGE_TYPES:
        raise ValueError("Message type must be push, in-app, both, poll or targeted")
    now = now or datetime.now(timezone.utc)
    if args.type != "targeted" and any(merged_values(args, TARGETED_FIELDS).values()):
        raise ValueError("targeted_type, audience_mode, audience and audience_salt only apply to type targeted")
    if args.type == "poll":
        return finished_plan(args, topic, test_mode, poll_data(args, test_mode, now))
    if any(merged_values(args, POLL_FIELDS).values()):
        raise ValueError("survey_id, question_id and choices only apply to polls")
    if args.type == "targeted":
        return finished_plan(args, topic, test_mode, targeted_data(args, test_mode, now))
    return finished_plan(args, topic, test_mode, ordinary_data(args, args.type, test_mode, now))


def ordinary_data(args, message_type, test_mode, now):
    """An announcement's payload of [message_type] (push, in-app or both)."""
    topic = getattr(args, "target", "all_users")
    if not args.title.strip() or not args.body.strip():
        raise ValueError("Add a title and message before previewing or sending")
    if getattr(args, "image", ""):
        image = urlparse(args.image)
        if image.scheme != "https" or not image.netloc or image.username or image.password:
            raise ValueError("Use an HTTPS image URL without embedded credentials")
    sound = getattr(args, "sound", "default")
    if sound not in ("default", "chime", "announcement", "silent"):
        raise ValueError("Choose a supported notification sound")
    data = {
        "title": args.title,
        "body": args.body.replace("\\n", "\n"),
        "type": message_type,
        "sound": sound,
        "action_label": getattr(args, "action_label", "View"),
        "show_action_in_push": getattr(args, "show_action_in_push", "true"),
        "show_action_in_app": getattr(args, "show_action_in_app", "true"),
        "category": getattr(args, "category", "ANNOUNCEMENT"),
    }
    for field in ("show_action_in_push", "show_action_in_app"):
        boolean(data[field], field)
    if getattr(args, "release_url", ""):
        url = urlparse(args.release_url)
        if url.scheme != "https" or url.netloc != "github.com" or url.query or url.fragment or not (url.path == "/boxcreate/boxlore/releases/latest" or url.path.startswith("/boxcreate/boxlore/releases/tag/")):
            raise ValueError("Use a boxlore GitHub release page")
    for field in ("route", "image"):
        if getattr(args, field, ""):
            data[field] = getattr(args, field)
    data.update(schedule_data(args, message_type, now))
    # Sent only when chosen, so messages without it keep their payload and approval digest.
    style = getattr(args, "style", "")
    if style:
        if style not in STYLES:
            raise ValueError("Choose a supported style, or leave it blank to let the category decide")
        data["style"] = style
    for field, choices, default in (
        ("presentation", ("compact", "fullscreen"), "compact"),
        ("tone", ("primary", "secondary", "tertiary", "error"), "primary"),
        ("image_style", ("banner", "cover"), "banner"),
    ):
        value = getattr(args, field, default)
        if value not in choices: raise ValueError(f"Choose a supported {field}")
        data[field] = value
    for field in ("release_alert", "include_play"):
        data[field] = str(boolean(getattr(args, field, "false"), field)).lower()
    if data["release_alert"] == "false" and getattr(args, "release_url", ""):
        raise ValueError("Enable Release alert to use a GitHub release page, or clear the release URL")
    if data["release_alert"] == "true" and getattr(args, "release_url", ""):
        data["release_url"] = args.release_url
    data["test_mode"] = str(test_mode).lower()
    code = getattr(args, "release_version_code", "0")
    if not str(code).isdigit() or int(code) > 2147483647: raise ValueError("Release version code must be a nonnegative whole number")
    data["release_version_code"] = str(int(code))
    if topic == "direct_users" and data["include_play"] == "true":
        raise ValueError("Choose all_users to include Google Play installs")
    if data["release_alert"] == "true" and topic not in ("direct_users", "debug_users", "test_users") and data["include_play"] != "true":
        raise ValueError("Release alerts must target direct_users unless Google Play is explicitly included")
    return data


def finished_plan(args, topic, test_mode, data):
    """The plan for [data] once it fits a topic message."""
    size = sum(len(key.encode("utf-8")) + len(value.encode("utf-8")) for key, value in data.items())
    if size > TOPIC_PAYLOAD_LIMIT:
        fix = "name fewer phones (each takes 12 bytes)" if data.get("type") == "targeted" else "link to the full notes"
        raise ValueError(
            f"Message data uses {size} bytes; topic messages allow {TOPIC_PAYLOAD_LIMIT}. "
            f"Shorten the message or {fix}, then preview again."
        )
    return {
        "topic": topic,
        "data": data,
        "collapse_key": getattr(args, "collapse_key", ""),
        "dry_run": boolean(getattr(args, "dry_run", "false"), "dry_run"),
        "test_mode": test_mode,
        "payload_bytes": size,
    }


def plan_digest(plan):
    return hashlib.sha256(json.dumps(plan, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


# The categories the support server lists. Feedback opened with any other shows and sends Feature idea.
FEEDBACK_CATEGORIES = ("feature", "bug", "audio", "other")


def openable_link(args):
    """The arguments with a card's plain app screen in its boxlore:// form (library -> boxlore://library).

    boxlore 0.0.35 and older open a card's link only in that form: a plain screen closes the card and
    opens nothing. Notifications open both forms on every version. A Feedback link must name one of
    FEEDBACK_CATEGORIES, if any. It runs before the plan, which the console shares rule for rule, so a
    preview and its send turn the same input into the same link.
    """
    from urllib.parse import parse_qs

    route = getattr(args, "route", "").strip()
    screen = route.split("://", 1)[1] if route.startswith(("boxlore://", "boxcast://")) else route
    if screen.startswith("feedback?"):
        categories = parse_qs(urlparse(screen).query).get("category", [])
        if any(category.strip() not in FEEDBACK_CATEGORIES for category in categories):
            raise ValueError("A Feedback link's category must be one of " + ", ".join(FEEDBACK_CATEGORIES))
    if not route or LINK_SCHEME.match(route) or args.type not in ("in-app", "both"):
        return args
    return argparse.Namespace(**{**vars(args), "route": "boxlore://" + route})


def _firebase_send(plan):
    # Only the sending path imports/initializes Firebase. Offline previews cannot send.
    import firebase_admin
    from firebase_admin import credentials, messaging

    creds_json = os.environ.get("FIREBASE_CREDENTIALS")
    if not creds_json:
        raise ValueError("FIREBASE_CREDENTIALS is required for provider validation or sending")
    firebase_admin.initialize_app(credentials.Certificate(json.loads(creds_json)))
    android = messaging.AndroidConfig(collapse_key=plan["collapse_key"]) if plan["collapse_key"] else None
    audience = {"condition": "'direct_users' in topics && !('play_users' in topics) && !('test_users' in topics)"} if plan["topic"] == "direct_users" else {"topic": plan["topic"]}
    return messaging.send(
        messaging.Message(data=plan["data"], android=android, **audience),
        dry_run=plan["dry_run"],
    )


def send_notification(args, *, sender=None):
    if args.type == "targeted" and os.environ.get("GITHUB_ACTIONS") == "true":
        # Run inputs and logs of this public repository can be read, so a list's ids never pass through them.
        raise ValueError("Delivery lists are never sent from GitHub Actions. Send them from a private sender.")
    plan = notification_plan(args)
    if boolean(getattr(args, "preview_only", "false"), "preview_only"):
        preview = {**plan, "approval_digest": plan_digest(plan), "mode": "offline-preview", "sent": False}
        rendered = json.dumps(preview, ensure_ascii=False, indent=2) + "\n"
        output = getattr(args, "preview_output", "")
        if output:
            Path(output).write_text(rendered, encoding="utf-8")
        else:
            print(rendered, end="")
        return preview
    if not plan["dry_run"] and getattr(args, "approval_digest", "") != plan_digest(plan):
        raise ValueError("Review the current preview and approve it before sending. Edited drafts need a new approval.")
    response = (sender or _firebase_send)(plan)
    if plan["dry_run"]:
        print(f"Provider validation passed for '{plan['topic']}'. No message sent. ID: {response}")
    else:
        print(f"FCM accepted the message for '{plan['topic']}'. Device delivery is not confirmed. ID: {response}")
    return {**plan, "mode": "provider-validation" if plan["dry_run"] else "send", "response": response}


def argument_parser():
    parser = argparse.ArgumentParser(description="Preview, validate or send an FCM announcement")
    parser.add_argument("--title", required=True)
    parser.add_argument("--body", required=True)
    parser.add_argument("--type", required=True)
    for name, default in (
        ("route", ""), ("image", ""), ("target", "all_users"),
        ("dry-run", "false"), ("test-mode", "false"), ("preview-only", "false"),
        ("preview-output", ""), ("collapse-key", ""), ("sound", "default"),
        ("presentation", "compact"), ("tone", "primary"), ("image-style", "banner"),
        ("style", ""), ("release-url", ""), ("release-alert", "false"), ("include-play", "false"), ("release-version-code", "0"), ("approval-digest", ""),
        ("action-label", "View"), ("show-action-in-push", "true"),
        ("show-action-in-app", "true"), ("category", "ANNOUNCEMENT"),
        ("message-id", ""), ("starts-at", ""), ("ends-at", ""), ("max-shows", ""), ("schedule", ""),
        ("survey-id", ""), ("question-id", ""), ("choices", ""),
        ("targeted-type", ""), ("audience-mode", ""), ("audience", ""), ("audience-salt", ""),
    ):
        parser.add_argument("--" + name, default=default)
    return parser


if __name__ == "__main__":
    try:
        send_notification(openable_link(argument_parser().parse_args()))
    except (ValueError, OSError) as error:
        print(f"Announcement stopped: {error}", file=sys.stderr)
        sys.exit(1)
