#!/usr/bin/env python3
"""Phase 8 end-to-end check on the running platform (docker compose).

    E2E_ADMIN_PASSWORD="$(cat ~/.schoolplat-admin2-password)" python3 scripts/e2e-phase8.py

Everything goes through Nginx, like the web application. It checks the administrative request
workflow (README §4.4, §7.3):
  1. people: a student, another student, a department manager (info), an administrative agent;
     the request service learns them from Kafka (user directory);
  2. request types: listed for everyone, editable only with platform:configure;
  3. submission: validation, attachment rules (type sniffing, required attachment), reference;
  4. who sees what: own / department / assigned / all, others get 404;
  5. assignment, status workflow (allowed and refused moves, reasons), history, comments
     (internal comments hidden from the requester), attachments (upload + download);
  6. cancellation by the requester, final statuses;
  7. notifications (request.events -> notification-service) and audit trail;
  8. metrics.
No credentials in this file: the admin password comes from E2E_ADMIN_PASSWORD (or a prompt),
test users get random passwords. The admin email comes from E2E_ADMIN_EMAIL or .env.
"""
import importlib.util
import json
import pathlib
import re
import secrets
import subprocess
import time
import urllib.error
import urllib.request
import uuid

ROOT = pathlib.Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("e2e_assistant", ROOT / "scripts" / "e2e-assistant.py")
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)               # admin email and password, http(), login(), check(), wait_for()
http, login, check, wait_for = base.http, base.login, base.check, base.wait_for

RUN = time.strftime("%H%M%S")
STUDENT_ROLE = "a0000000-0000-4000-8000-000000000001"
AGENT_ROLE = "a0000000-0000-4000-8000-000000000002"
MANAGER_ROLE = "a0000000-0000-4000-8000-000000000003"
REQUESTS = "/api/v1/requests"
PDF = b"%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n"
PNG = bytes.fromhex("89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c489"
                    "0000000d4944415478da63f8ffff3f0005fe02fea7d6a4c50000000049454e44ae426082")


# ------------------------------------------------------------------------------------ helpers
def create_user(admin, kind, first, extra, roles):
    email = f"e2e8.{first.lower()}.{RUN}@univ.local"
    status, body = http("POST", "/api/v1/users", admin, {
        "email": email, "firstName": first, "lastName": "Phase8", "userType": kind, "initialRoles": roles} | extra)
    assert status == 201, (status, body)
    pattern = re.compile(rf"activation link for {re.escape(email)}: \S*token=([A-Za-z0-9_\-]+)")

    def link():
        logs = subprocess.run(["docker", "compose", "logs", "--since", "10m", "identity-service"],
                              capture_output=True, text=True, cwd=ROOT).stdout
        m = pattern.search(logs)
        return m and m.group(1)
    token = wait_for(link, 60, 2)
    assert token, f"no activation link for {email}"
    password = secrets.token_urlsafe(18) + "Aa1!"
    status, _ = http("POST", "/api/v1/auth/activate", body={"token": token, "password": password})
    assert status in (200, 204), status
    return body["id"], login(email, password)


def multipart(path, token, fields, files):
    """POST multipart/form-data; files = [(part name, filename, content type, bytes)]."""
    boundary = uuid.uuid4().hex
    data = b"".join(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
                    for k, v in fields.items())
    for name, filename, ctype, content in files:
        data += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; filename=\"{filename}\"\r\n"
                 f"Content-Type: {ctype}\r\n\r\n").encode() + content + b"\r\n"
    data += f"--{boundary}--\r\n".encode()
    req = urllib.request.Request(base.API + path, data=data, method="POST", headers={
        "Authorization": f"Bearer {token}", "Content-Type": f"multipart/form-data; boundary={boundary}"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        text = e.read().decode()
        try:
            return e.code, json.loads(text)
        except json.JSONDecodeError:
            return e.code, text


def download(path, token):
    req = urllib.request.Request(base.API + path, headers={"Authorization": f"Bearer {token}"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, r.read(), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, b"", {}


def submit(token, type_code, subject, files=()):
    return multipart(REQUESTS, token, {"typeCode": type_code, "subject": subject,
                                       "description": f"Demande de test E2E phase 8 ({RUN})."}, list(files))


def move(token, request_id, status, reason=None):
    return http("POST", f"{REQUESTS}/{request_id}/transitions", token,
                {"status": status} | ({"reason": reason} if reason else {}))


def notifications(token):
    status, body = http("GET", "/api/v1/notifications?size=100", token)
    return body["content"] if status == 200 else []


def notified(token, request_id, title_part):
    return next((n for n in notifications(token)
                 if n["link"] == f"/requests/{request_id}" and title_part in n["title"]), None)


def audit(admin, query):
    status, body = http("GET", f"/api/v1/audit/events?{query}", admin)
    return body["content"] if status == 200 else []


def metric(service, port, name):
    text = subprocess.run(["docker", "compose", "exec", "-T", service, "sh", "-c",
                           f"wget -qO- http://localhost:{port}/actuator/prometheus"],
                          capture_output=True, text=True, cwd=ROOT).stdout
    return [line for line in text.splitlines() if line.startswith(name)]


# --------------------------------------------------------------------------------------- main
def main():
    admin = login(base.ADMIN_EMAIL, base.ADMIN_PASSWORD)
    _, me = http("GET", "/api/v1/auth/me", admin)
    admin_id = me["userId"]

    # ------------------------------------------------------------ 1. people
    student_id, student = create_user(admin, "STUDENT", "Etudiant", {
        "programmeCode": "ing-info", "studentNumber": f"E8A{RUN}"}, [{"roleId": STUDENT_ROLE}])
    other_id, other = create_user(admin, "STUDENT", "Autre", {
        "programmeCode": "lic-math", "studentNumber": f"E8B{RUN}"}, [{"roleId": STUDENT_ROLE}])
    manager_id, manager = create_user(admin, "TEACHER", "Responsable", {"departmentCode": "info"},
                                      [{"roleId": MANAGER_ROLE, "departmentScope": "info"}])
    agent_id, agent = create_user(admin, "STAFF", "Agent", {"departmentCode": "scolarite", "staffUnit": "Scolarité"},
                                  [{"roleId": AGENT_ROLE}])
    check(True, "admin registers 2 students, a department manager (info) and an administrative agent")

    def in_staff_list():
        status, staff = http("GET", f"{REQUESTS}/staff?departmentCode=info", manager)
        return status == 200 and any(s["id"] == manager_id for s in staff) and staff
    staff = wait_for(in_staff_list, 60, 2)
    check(staff and all(s["userType"] != "STUDENT" for s in staff),
          "request-service learned the new staff from Kafka (assignable staff list, no students)", str(staff)[:200])

    # ------------------------------------------------------------ 2. request types
    status, types = http("GET", f"{REQUESTS}/types", student)
    codes = {t["code"] for t in types} if status == 200 else set()
    check({"attestation-scolarite", "reclamation-note", "convention-stage"} <= codes,
          "a student lists the request types", str(codes))
    status, _ = http("POST", f"{REQUESTS}/types", student, {"code": f"e2e-{RUN}", "details": {
        "label": "x", "active": True, "sortOrder": 1, "requiresAttachment": False}})
    check(status == 403, "a student cannot create a request type (403)", str(status))
    status, created = http("POST", f"{REQUESTS}/types", admin, {"code": f"e2e-type-{RUN}", "details": {
        "label": f"Type E2E {RUN}", "description": "Créé par le test", "handlingDepartment": "scolarite",
        "requiresAttachment": False, "active": True, "sortOrder": 900}})
    check(status == 201 and created["handlingDepartment"] == "scolarite", "the admin creates a request type", str(status))
    status, updated = http("PUT", f"{REQUESTS}/types/e2e-type-{RUN}", admin, {
        "label": f"Type E2E {RUN}", "handlingDepartment": "scolarite", "requiresAttachment": False,
        "active": False, "sortOrder": 900})
    _, active_types = http("GET", f"{REQUESTS}/types", student)
    check(status == 200 and updated["active"] is False
          and f"e2e-type-{RUN}" not in {t["code"] for t in active_types},
          "a deactivated type is hidden from students", str(status))
    status, _ = submit(student, f"e2e-type-{RUN}", "Type inactif")
    check(status == 400, "submitting with an inactive type is refused (400)", str(status))

    # ------------------------------------------------------------ 3. submission
    status, body = submit(student, "reclamation-note", "")
    check(status == 400, "empty subject refused (400)", str(status))
    status, _ = submit(student, "convention-stage", "Convention sans fichier")
    check(status == 400, "a type that needs an attachment refuses a request without one (400)", str(status))
    status, _ = submit(student, "reclamation-note", "Faux PDF",
                       [("files", "copie.pdf", "application/pdf", b"MZ\x90\x00 not really a pdf")])
    check(status in (400, 415), "a file whose content is not an allowed type is refused", str(status))
    status, _ = submit(manager, "reclamation-note", "Le responsable ne peut pas soumettre")
    check(status == 403, "staff without request:create cannot submit (403)", str(status))

    status, rec = submit(student, "reclamation-note", "Note de l'examen d'algorithmique",
                         [("files", "copie.pdf", "application/pdf", PDF)])
    check(status == 201 and re.fullmatch(r"DEM-\d{4}-\d{6}", rec["summary"]["reference"])
          and rec["summary"]["status"] == "SUBMITTED", "a student submits a grade complaint with a PDF (reference DEM-…)",
          str(rec)[:200])
    rec_id = rec["summary"]["id"]
    check(rec["summary"]["departmentCode"] == "info" and rec["summary"]["requester"]["name"],
          "routed to the student's department (info), requester name known", str(rec["summary"]))
    check(rec["actions"]["transitions"] == ["CANCELLED"] and not rec["actions"]["commentInternal"],
          "the requester may only cancel, and has no internal comments", str(rec["actions"]))
    status, att = submit(student, "attestation-scolarite", "Attestation pour la banque")
    check(status == 201 and att["summary"]["departmentCode"] == "scolarite",
          "a certificate request goes to the registrar's office (scolarite)", str(status))
    att_id = att["summary"]["id"]
    status, conv = submit(student, "convention-stage", "Convention stage été",
                          [("files", "convention.pdf", "application/pdf", PDF)])
    check(status == 201, "an internship agreement with its required file is accepted", str(status))
    conv_id = conv["summary"]["id"]

    # ------------------------------------------------------------ 4. who sees what
    status, mine = http("GET", f"{REQUESTS}?view=MINE", student)
    check(status == 200 and {rec_id, att_id, conv_id} <= {r["id"] for r in mine["content"]},
          "the student lists their 3 requests", str(status))
    status, _ = http("GET", f"{REQUESTS}/{rec_id}", other)
    check(status == 404, "another student gets 404 on it", str(status))
    status, others = http("GET", REQUESTS, other)
    check(status == 200 and rec_id not in {r["id"] for r in others["content"]}, "and does not see it in a list")
    status, dept = http("GET", f"{REQUESTS}?size=100", manager)
    ids = {r["id"] for r in dept["content"]} if status == 200 else set()
    check(rec_id in ids and conv_id in ids and att_id not in ids,
          "the info manager sees info requests, not scolarite ones", f"{status} {len(ids)}")
    status, _ = http("GET", f"{REQUESTS}/{rec_id}", agent)
    check(status == 404, "the agent does not see an unassigned request (404)", str(status))
    status, _ = http("GET", f"{REQUESTS}/{rec_id}", admin)
    check(status == 200, "the admin sees every request", str(status))
    status, _ = http("GET", REQUESTS)
    check(status == 401, "anonymous access refused (401)", str(status))

    # ------------------------------------------------------------ 5. assignment and workflow
    status, _ = http("PUT", f"{REQUESTS}/{rec_id}/assignee", student, {"assigneeId": manager_id})
    check(status == 403, "a student cannot assign (403)", str(status))
    status, _ = http("PUT", f"{REQUESTS}/{rec_id}/assignee", manager, {"assigneeId": other_id})
    check(status == 400, "a request cannot be assigned to a student (400)", str(status))
    status, _ = http("PUT", f"{REQUESTS}/{att_id}/assignee", manager, {"assigneeId": agent_id})
    check(status in (403, 404), "the info manager cannot assign a scolarite request", str(status))
    status, assigned = http("PUT", f"{REQUESTS}/{att_id}/assignee", admin, {"assigneeId": agent_id})
    check(status == 200 and assigned["summary"]["assignee"]["id"] == agent_id,
          "the admin assigns the certificate request to the agent", str(status))
    status, assigned_list = http("GET", f"{REQUESTS}?view=ASSIGNED_TO_ME", agent)
    check(status == 200 and [r["id"] for r in assigned_list["content"]] == [att_id],
          "the agent now sees exactly that request", str(status))
    status, assigned = http("PUT", f"{REQUESTS}/{rec_id}/assignee", manager, {"assigneeId": manager_id})
    check(status == 200, "the info manager takes the grade complaint", str(status))

    status, _ = move(student, rec_id, "APPROVED")
    check(status in (403, 409), "the requester cannot approve their own request", str(status))
    status, _ = move(manager, rec_id, "APPROVED")
    check(status == 409, "SUBMITTED -> APPROVED is not a valid move (409)", str(status))
    status, detail = move(manager, rec_id, "UNDER_REVIEW")
    check(status == 200 and detail["summary"]["status"] == "UNDER_REVIEW", "manager: SUBMITTED -> UNDER_REVIEW")
    status, _ = move(manager, rec_id, "NEED_MORE_INFORMATION")
    check(status == 400, "asking for more information needs a reason (400)", str(status))
    status, detail = move(manager, rec_id, "NEED_MORE_INFORMATION", "Précisez le module et la date de l'examen.")
    check(status == 200 and detail["summary"]["status"] == "NEED_MORE_INFORMATION",
          "manager: UNDER_REVIEW -> NEED_MORE_INFORMATION with a reason")
    status, detail = http("POST", f"{REQUESTS}/{rec_id}/comments", manager,
                          {"body": "Note interne : vérifier avec l'enseignant.", "internal": True})
    check(status == 201, "the manager writes an internal comment", str(status))
    status, _ = http("POST", f"{REQUESTS}/{rec_id}/comments", student, {"body": "interne ?", "internal": True})
    check(status == 403, "the student cannot write an internal comment (403)", str(status))
    status, detail = http("POST", f"{REQUESTS}/{rec_id}/comments", student,
                          {"body": "Module Algorithmique 2, examen du 12 novembre.", "internal": False})
    check(status == 201 and detail["summary"]["status"] == "UNDER_REVIEW",
          "the student's reply puts the request back UNDER_REVIEW by itself", str(status))
    status, detail = multipart(f"{REQUESTS}/{rec_id}/attachments", student, {},
                               [("file", "convocation.png", "image/png", PNG)])
    check(status == 201 and len(detail["attachments"]) == 2, "the student adds a PNG attachment", str(status))
    status, _ = multipart(f"{REQUESTS}/{rec_id}/attachments", student, {},
                          [("file", "photo.png", "image/png", PDF)])
    check(status in (400, 415), "a file whose name and content disagree is refused", str(status))
    status, seen = http("GET", f"{REQUESTS}/{rec_id}", student)
    check(status == 200 and all(not c["internal"] for c in seen["comments"]) and len(seen["comments"]) == 1,
          "the requester never sees internal comments", str([c["internal"] for c in seen.get("comments", [])]))
    status, staff_view = http("GET", f"{REQUESTS}/{rec_id}", manager)
    check(status == 200 and len(staff_view["comments"]) == 2, "staff see both comments", str(status))
    first = seen["attachments"][0]
    status, content, headers = download(f"{REQUESTS}/{rec_id}/attachments/{first['id']}/content", manager)
    check(status == 200 and content == PDF and "attachment" in headers.get("Content-Disposition", ""),
          "staff download the original PDF (same bytes, as an attachment)", str(status))
    status, _, _ = download(f"{REQUESTS}/{rec_id}/attachments/{first['id']}/content", other)
    check(status == 404, "another student cannot download it (404)", str(status))
    status, detail = move(manager, rec_id, "APPROVED")
    check(status == 200, "manager: UNDER_REVIEW -> APPROVED", str(status))
    status, detail = move(manager, rec_id, "CLOSED")
    check(status == 200 and detail["summary"]["closedAt"] and not detail["actions"]["transitions"],
          "manager: APPROVED -> CLOSED (final, no more moves)", str(status))
    history = [(h["fromStatus"], h["toStatus"]) for h in detail["history"]]
    check(history == [(None, "SUBMITTED"), ("SUBMITTED", "UNDER_REVIEW"), ("UNDER_REVIEW", "NEED_MORE_INFORMATION"),
                      ("NEED_MORE_INFORMATION", "UNDER_REVIEW"), ("UNDER_REVIEW", "APPROVED"),
                      ("APPROVED", "CLOSED")], "the full status history is recorded in order", str(history))
    status, _ = http("POST", f"{REQUESTS}/{rec_id}/comments", student, {"body": "merci", "internal": False})
    check(status == 409, "a closed request can no longer be commented (409)", str(status))

    # agent processes the certificate: reject needs a reason
    status, _ = move(agent, att_id, "UNDER_REVIEW")
    status2, detail = move(agent, att_id, "REJECTED", "Frais d'inscription non réglés.")
    check(status == 200 and status2 == 200 and detail["summary"]["status"] == "REJECTED",
          "the agent reviews and rejects the certificate request with a reason", f"{status} {status2}")

    # ------------------------------------------------------------ 6. cancellation
    status, detail = move(student, conv_id, "CANCELLED")
    check(status == 200 and detail["summary"]["status"] == "CANCELLED", "the student cancels their internship request")
    status, _ = move(manager, conv_id, "UNDER_REVIEW")
    check(status == 409, "a cancelled request cannot be reopened (409)", str(status))
    status, filtered = http("GET", f"{REQUESTS}?view=MINE&status=CANCELLED", student)
    check(status == 200 and [r["id"] for r in filtered["content"]] == [conv_id], "filter by status works", str(status))

    # ------------------------------------------------------------ 7. notifications and audit
    got = wait_for(lambda: notified(student, rec_id, "enregistrée"), 30, 2)
    check(got, "the student is notified that the request was registered")
    got = wait_for(lambda: notified(student, rec_id, "Demande " + rec["summary"]["reference"]), 30, 2)
    check(got, "the student is notified of status changes", str([n["title"] for n in notifications(student)][:8]))
    got = wait_for(lambda: notified(student, att_id, "Demande " + att["summary"]["reference"]), 30, 2)
    check(got and "Frais d'inscription" in got["body"], "the rejection notification shows the reason")
    got = wait_for(lambda: notified(agent, att_id, "assignée"), 30, 2)
    check(got, "the agent is notified of the assignment")
    got = wait_for(lambda: notified(manager, rec_id, "demandeur"), 30, 2)
    check(got, "the assignee is notified when the requester writes")
    time.sleep(2)
    check(not notified(manager, rec_id, "assignée"), "nobody is notified of their own action (self-assignment)")
    rec_notes = [n for n in notifications(student) if n["link"] == f"/requests/{rec_id}"]
    check(all("Note interne" not in n["body"] for n in rec_notes), "comment texts never leave the service")

    trail = wait_for(lambda: (t := audit(admin, f"subjectId={rec_id}&size=100"))
                     and len([e for e in t if e["eventType"] == "RequestStatusChanged"]) >= 5 and t, 30, 2)
    types_seen = {e["eventType"] for e in trail or []}
    check({"RequestSubmitted", "RequestAssigned", "RequestStatusChanged", "RequestCommentAdded",
           "RequestAttachmentAdded"} <= types_seen, "the audit log has the whole request trail", str(types_seen))
    if trail:
        submitted = next(e for e in trail if e["eventType"] == "RequestSubmitted")
        check(submitted["actorId"] == student_id, "submission attributed to the student")
        commented = [e["actorId"] for e in trail if e["eventType"] == "RequestCommentAdded"]
        check(set(commented) == {manager_id, student_id}, "comments attributed to their authors", str(commented))
        check("Note interne" not in json.dumps(trail), "comment texts are not in the audit log")

    # ------------------------------------------------------------ 8. metrics
    submitted = metric("request-service", 8083, "requests_submitted_total")
    check(submitted, "requests_submitted_total is exported", str(submitted[:2]))
    changes = metric("request-service", 8083, "requests_status_changes_total")
    check(changes, "requests_status_changes_total is exported", str(changes[:2]))

    base.finish()


if __name__ == "__main__":
    main()
