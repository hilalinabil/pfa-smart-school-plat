#!/usr/bin/env python3
"""Phase 7 end-to-end check on the running platform (docker compose, profile "mailpit").

    E2E_ADMIN_PASSWORD="$(cat ~/.schoolplat-admin2-password)" python3 scripts/e2e-phase7.py

Everything goes through Nginx, like the web application, except the emails, which are read from
Mailpit's API (http://127.0.0.1:${MAILPIT_UI_PORT}). It checks:
  1. a new account gets its activation email, and the link in the email activates it;
  2. in-app notifications: welcome, unread count, mark read, ownership, preferences;
  3. "forgot password": same answer for unknown emails, email with a one-time link, sessions revoked;
  4. a document upload notifies the uploader when it is indexed;
  5. the audit log: who did what, no secrets, scope, append-only in the database;
  6. reliability: an SMTP outage is absorbed by retries; a longer one parks the command on the
     dead-letter topic and scripts/dlt.py replays it (skip with E2E_SKIP_OUTAGE=1: ~2 minutes);
  7. metrics.
The admin email comes from E2E_ADMIN_EMAIL or .env BOOTSTRAP_ADMIN_EMAIL.
"""
import calendar
import importlib.util
import json
import os
import pathlib
import re
import secrets
import subprocess
import sys
import time
import urllib.parse
import urllib.request
import uuid

ROOT = pathlib.Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("e2e_assistant", ROOT / "scripts" / "e2e-assistant.py")
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)               # admin email and password, http(), login(), check(), wait_for()
http, login, check, wait_for, env_file_value = base.http, base.login, base.check, base.wait_for, base.env_file_value

MAILPIT = os.environ.get("MAILPIT_URL") or f"http://127.0.0.1:{env_file_value('MAILPIT_UI_PORT') or 8025}"
RUN = time.strftime("%H%M%S")
STUDENT_ROLE = "a0000000-0000-4000-8000-000000000001"


# ------------------------------------------------------------------------------------ helpers
def mailpit(path):
    with urllib.request.urlopen(MAILPIT + path, timeout=10) as r:
        return json.loads(r.read().decode())


def emails_to(address):
    query = urllib.parse.quote(f'to:"{address}"')
    try:
        return mailpit(f"/api/v1/search?query={query}&limit=50")["messages"]
    except OSError:                         # Mailpit restarting (outage checks): ask again later
        return []


def mailpit_ready():
    try:
        return mailpit("/api/v1/info")
    except OSError:
        return None


def email_text(message_id):
    return mailpit(f"/api/v1/message/{message_id}")


def wait_email(address, subject_part, count=1, timeout=60):
    def found():
        matching = [m for m in emails_to(address) if subject_part in m["Subject"]]
        return matching if len(matching) >= count else None
    return wait_for(found, timeout, 2)


def wait_email_since(address, subject_part, since, timeout=90):
    """An email received after `since` (epoch seconds): counting is unreliable across Mailpit restarts."""
    def found():
        for m in emails_to(address):
            created = calendar.timegm(time.strptime(m["Created"][:19], "%Y-%m-%dT%H:%M:%S"))
            if subject_part in m["Subject"] and created >= since - 2:
                return m
        return None
    return wait_for(found, timeout, 2)


def link_token(message, param="token"):
    m = re.search(rf"https?://\S+?[?&]{param}=([A-Za-z0-9_\-]+)", message["Text"])
    return m and m.group(1)


def compose(*args, check_ok=True):
    result = subprocess.run(["docker", "compose", *args], capture_output=True, text=True, cwd=ROOT)
    if check_ok and result.returncode != 0:
        raise RuntimeError(result.stderr)
    return result.stdout


def notifications(token, query=""):
    status, body = http("GET", f"/api/v1/notifications{query}", token)
    return body if status == 200 else {"content": [], "totalElements": -1, "status": status}


def audit(admin, query):
    status, body = http("GET", f"/api/v1/audit/events?{query}", admin)
    return body["content"] if status == 200 else []


def dlt_pending(topic):
    listing = subprocess.run([sys.executable, str(ROOT / "scripts" / "dlt.py")], capture_output=True, text=True).stdout
    m = re.search(rf"{re.escape(topic)}\s+\d+\s+\d+\s+(\d+)", listing)
    return m and int(m.group(1)) > 0


def metric(service, port, name):
    text = compose("exec", "-T", service, "sh", "-c",
                   f"wget -qO- http://localhost:{port}/actuator/prometheus 2>/dev/null || "
                   f"curl -s http://localhost:{port}/actuator/prometheus", check_ok=False)
    metric_name, _, label = name.partition("{")
    pattern = re.compile(rf"^{re.escape(metric_name)}\{{[^}}]*{re.escape(label)}")
    return [line for line in text.splitlines() if pattern.search(line)]


# --------------------------------------------------------------------------------------- main
def main():
    try:
        mailpit("/api/v1/info")
    except OSError as e:
        sys.exit(f"Mailpit is not reachable on {MAILPIT} ({e}). Is 'mailpit' in COMPOSE_PROFILES?")
    admin = login(base.ADMIN_EMAIL, base.ADMIN_PASSWORD)
    status, me = http("GET", "/api/v1/auth/me", admin)
    admin_id = me["userId"]

    # ------------------------------------------------------------ 1. activation email
    email = f"e2e7.etudiant.{RUN}@univ.local"
    status, user = http("POST", "/api/v1/users", admin, {
        "email": email, "firstName": "Etudiant", "lastName": "Phase7", "userType": "STUDENT",
        "programmeCode": "ing-info", "studentNumber": f"E7{RUN}", "initialRoles": [{"roleId": STUDENT_ROLE}]})
    check(status == 201, "admin registers a student", str(status))
    user_id = user["id"]
    mails = wait_email(email, "Activez votre compte")
    check(mails, "activation email arrives (Mailpit)")
    message = email_text(mails[0]["ID"])
    token = link_token(message)
    check(token and "expire le" in message["Text"] and "Activer mon compte" in message["HTML"],
          "email has the link (text + HTML) and its expiry date in French")
    password = secrets.token_urlsafe(18) + "Aa1!"
    status, _ = http("POST", "/api/v1/auth/activate", body={"token": token, "password": password})
    check(status == 204, "the link from the email activates the account", str(status))
    student = login(email, password)

    # ------------------------------------------------------------ 2. in-app notifications
    welcome = wait_for(lambda: notifications(student)["totalElements"] >= 1, 30, 1)
    page = notifications(student)
    check(welcome and page["content"][0]["title"] == "Bienvenue sur la plateforme",
          "welcome notification after activation", str(page)[:200])
    status, count = http("GET", "/api/v1/notifications/unread-count", student)
    check(status == 200 and count["unread"] == 1, "unread count = 1", str(count))
    nid = page["content"][0]["id"]
    status, _ = http("POST", f"/api/v1/notifications/{nid}/read", admin)
    check(status == 404, "another user cannot touch it (404)", str(status))
    status, read = http("POST", f"/api/v1/notifications/{nid}/read", student)
    check(status == 200 and read["readAt"], "the owner marks it read")
    status, prefs = http("PUT", "/api/v1/notifications/preferences", student,
                         {"preferences": [{"category": "DOCUMENT_INDEXING", "enabled": False}]})
    settings = {p["category"]: p["enabled"] for p in prefs["preferences"]} if status == 200 else {}
    check(settings.get("DOCUMENT_INDEXING") is False and settings.get("ACCOUNT") is True,
          "preferences can switch a category off", str(settings))
    status, _ = http("GET", "/api/v1/notifications")
    check(status == 401, "anonymous access refused (401)", str(status))

    # ------------------------------------------------------------ 3. forgot password
    unknown = f"nobody.{RUN}@univ.local"
    s1, b1 = http("POST", "/api/v1/auth/password-reset/request", body={"email": unknown})
    s2, b2 = http("POST", "/api/v1/auth/password-reset/request", body={"email": email.upper()})
    check(s1 == s2 == 202 and b1 == b2, "same answer (202) for an unknown and a real email", f"{s1} {s2}")
    mails = wait_email(email, "Réinitialisation")
    check(mails, "reset email arrives")
    time.sleep(3)
    check(not emails_to(unknown), "no email for the unknown address")
    s3, _ = http("POST", "/api/v1/auth/password-reset/request", body={"email": email})
    time.sleep(4)
    check(s3 == 202 and len([m for m in emails_to(email) if "Réinitialisation" in m["Subject"]]) == 1,
          "a second request within a minute sends nothing more")
    reset_token = link_token(email_text(mails[0]["ID"]))
    new_password = secrets.token_urlsafe(18) + "Bb2!"
    status, _ = http("POST", "/api/v1/auth/password-reset/confirm",
                     body={"token": reset_token, "newPassword": new_password})
    check(status == 204, "new password set with the emailed link", str(status))
    s_old, _ = http("POST", "/api/v1/auth/login", body={"email": email, "password": password})
    s_new, _ = http("POST", "/api/v1/auth/login", body={"email": email, "password": new_password})
    check(s_old == 401 and s_new == 200, "old password refused, new one works", f"{s_old} {s_new}")
    status, _ = http("POST", "/api/v1/auth/password-reset/confirm",
                     body={"token": reset_token, "newPassword": new_password + "x"})
    check(status == 400, "the link works only once (400)", str(status))
    student = login(email, new_password)

    # ------------------------------------------------------------ 4. indexing notification
    before = notifications(admin, "?size=100")["totalElements"]
    boundary = uuid.uuid4().hex
    text = ("Note E2E phase 7. La cafétéria du campus est ouverte de 7 h 30 à 18 h du lundi au vendredi. ") * 3
    fields = {"title": f"Note cafétéria E2E {RUN}", "categoryCode": "vie-etudiante", "visibility": "PUBLIC"}
    parts = b"".join(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
                     for k, v in fields.items())
    parts += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"cafeteria.txt\"\r\n"
              f"Content-Type: text/plain\r\n\r\n").encode() + text.encode() + f"\r\n--{boundary}--\r\n".encode()
    req = urllib.request.Request(base.API + "/api/v1/documents", data=parts, method="POST", headers={
        "Authorization": f"Bearer {admin}", "Content-Type": f"multipart/form-data; boundary={boundary}"})
    with urllib.request.urlopen(req, timeout=60) as r:
        doc = json.loads(r.read().decode())
    ready = wait_for(lambda: next((n for n in notifications(admin, "?size=20")["content"]
                                   if n["link"] == f"/documents/{doc['id']}"), None), 180, 3)
    check(ready and ready["title"] == "Document prêt pour l'assistant",
          "the uploader is notified when the document is indexed", str(ready)[:200])
    check(notifications(admin, "?size=100")["totalElements"] == before + 1, "exactly one notification for it")
    http("DELETE", f"/api/v1/documents/{doc['id']}", admin)

    # ------------------------------------------------------------ 5. audit log
    def user_trail():
        return {e["eventType"]: e for e in audit(admin, f"subjectId={user_id}&size=100")}
    trail = wait_for(lambda: (t := user_trail()) and {"UserRegistered", "AccountCreated", "AccountActivated",
                                                        "PasswordChanged"} <= set(t) and t, 30, 2)
    check(trail, "audit trail of the new user: registered, account created, activated, password changed",
          str(sorted(user_trail())))
    if trail:
        check(trail["UserRegistered"]["actorId"] == admin_id, "registration attributed to the admin")
        check(trail["AccountActivated"]["actorId"] == user_id, "activation attributed to the user")
        check(trail["PasswordChanged"]["details"].get("method") == "RESET", "password change recorded as RESET")
    dump = json.dumps(audit(admin, "size=200"))
    check(reset_token not in dump and token not in dump and "token=" not in dump,
          "no activation or reset token anywhere in the audit log")
    deleted = wait_for(lambda: audit(admin, f"subjectId={doc['id']}&eventType=DocumentDeleted"), 30, 2)
    check(deleted and deleted[0]["actorId"] == admin_id and deleted[0]["subjectType"] == "DOCUMENT",
          "document deletion audited with its actor")
    status, _ = http("GET", "/api/v1/audit/events", student)
    check(status == 403, "a student cannot read the audit log (403)", str(status))
    db = env_file_value("AUDIT_DB_NAME") or "audit_db"
    refused = compose("exec", "-T", "postgres", "sh", "-c",
                      f'psql -U "$POSTGRES_USER" -d {db} -c "delete from audit_log" 2>&1', check_ok=False)
    check("append-only" in refused, "the database refuses to delete audit entries", refused.strip()[:120])

    # ------------------------------------------------------------ 6. reliability
    if os.environ.get("E2E_SKIP_OUTAGE") == "1":
        print("SKIP SMTP outage checks (E2E_SKIP_OUTAGE=1)")
    else:
        # 6a. short outage: retries absorb it
        compose("stop", "mailpit")
        time.sleep(61)                                   # past the one-request-per-minute throttle
        asked = time.time()
        s, _ = http("POST", "/api/v1/auth/password-reset/request", body={"email": email})
        time.sleep(8)
        compose("start", "mailpit")
        wait_for(mailpit_ready, 30, 1)
        got = wait_email_since(email, "Réinitialisation", asked)
        check(s == 202 and got, "SMTP down for ~10 s: the email still arrives (retried)")

        # 6b. long outage: dead-letter topic, then replay
        compose("stop", "mailpit")
        time.sleep(61)
        asked = time.time()
        http("POST", "/api/v1/auth/password-reset/request", body={"email": email})
        parked = wait_for(lambda: dlt_pending("notification.commands.notification-service.dlt"), 150, 5)
        check(parked, "SMTP down for > 1 min: the command is parked on the dead-letter topic")
        compose("start", "mailpit")
        wait_for(mailpit_ready, 30, 1)
        replay = subprocess.run([sys.executable, str(ROOT / "scripts" / "dlt.py"), "replay",
                                 "notification.commands.notification-service.dlt"], capture_output=True, text=True)
        check(replay.returncode == 0 and "replayed to notification.commands" in replay.stdout,
              "scripts/dlt.py replays it", replay.stdout[-200:] + replay.stderr[-200:])
        got = wait_email_since(email, "Réinitialisation", asked, timeout=60)
        check(got, "after the replay the email arrives")

    # ------------------------------------------------------------ 7. metrics
    sent = metric("notification-service", 8085, 'notification_emails_total{outcome="sent"')
    check(sent, "notification_emails_total counts sent emails", str(sent))
    recorded = metric("audit-service", 8086, 'audit_events_total{outcome="recorded"')
    check(recorded, "audit_events_total counts recorded events", str(recorded[:2]))

    base.finish()


if __name__ == "__main__":
    main()
