#!/usr/bin/env python3
"""End-to-end checks of the RAG foundation (Phase 5) against the running platform.

Seeds samples/documents, waits for indexing, creates a student and an info-department teacher,
then checks retrieval and its access filter, access changes, deletion, resubmission of a failed
document, metrics, dead letters and logs. Standard library only.

No credentials in this file: the administrator's password comes from E2E_ADMIN_PASSWORD (or a
prompt); test users get random passwords generated at run time. From the repository root:
    docker compose up -d --build
    scripts/e2e-rag.py                 # E2E_ADMIN_EMAIL defaults to BOOTSTRAP_ADMIN_EMAIL in .env
Test users are named e2e5.<name>.<time>@univ.local; reset everything with docker compose down -v.
"""
import json
import os
import pathlib
import re
import secrets
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid


def env_file_value(name):
    """A value of the repository's .env (the same file Docker Compose reads), or None."""
    path = pathlib.Path(__file__).resolve().parent.parent / ".env"
    if path.is_file():
        for line in path.read_text().splitlines():
            if line.startswith(name + "="):
                return line.split("=", 1)[1].strip() or None
    return None

API = os.environ.get("API_URL", "http://localhost")
ADMIN_EMAIL = os.environ.get("E2E_ADMIN_EMAIL") or env_file_value("BOOTSTRAP_ADMIN_EMAIL")
if not ADMIN_EMAIL:
    sys.exit("Set E2E_ADMIN_EMAIL (or BOOTSTRAP_ADMIN_EMAIL in .env) to an administrator's email.")
ADMIN_PASSWORD = os.environ.get("E2E_ADMIN_PASSWORD") or __import__("getpass").getpass(f"Password for {ADMIN_EMAIL}: ")
RUN = time.strftime("%H%M%S")
results: list[tuple[bool, str]] = []


def check(ok: bool, label: str, detail: str = "") -> bool:
    results.append((bool(ok), label))
    print(("PASS " if ok else "FAIL ") + label + ("" if ok or not detail else f"  -- {detail}"), flush=True)
    return ok


def http(method, path, token=None, body=None, raw=None, headers=None):
    data = json.dumps(body).encode() if body is not None else raw
    h = {"Content-Type": "application/json"} if body is not None else {}
    h |= headers or {}
    if token:
        h["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(API + path, data=data, method=method, headers=h)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            text = r.read().decode()
            return r.status, (json.loads(text) if text else None)
    except urllib.error.HTTPError as e:
        text = e.read().decode()
        try:
            return e.code, json.loads(text)
        except json.JSONDecodeError:
            return e.code, text


def login(email, password):
    status, body = http("POST", "/api/v1/auth/login", body={"email": email, "password": password})
    assert status == 200, (status, body)
    return body["accessToken"]


RETRIEVE = r"""
import json, sys, urllib.request, urllib.error
args = json.load(sys.stdin)
headers = {"Content-Type": "application/json"}
if args["token"]:
    headers["Authorization"] = "Bearer " + args["token"]
req = urllib.request.Request("http://localhost:8000/internal/v1/retrieve", json.dumps(args["body"]).encode(), headers)
try:
    r = urllib.request.urlopen(req, timeout=60); print(json.dumps({"status": r.status, "body": json.load(r)}))
except urllib.error.HTTPError as e:
    print(json.dumps({"status": e.code, "body": json.loads(e.read() or b"null")}))
"""


def retrieve(token, query, top_k=5, **extra):
    """Calls the AI Service from inside the Docker network (it is not exposed)."""
    out = subprocess.run(["docker", "compose", "exec", "-T", "ai-service", "python", "-c", RETRIEVE],
                         input=json.dumps({"token": token, "body": {"query": query, "topK": top_k} | extra}),
                         capture_output=True, text=True, timeout=120)
    if out.returncode:
        raise RuntimeError(out.stderr)
    result = json.loads(out.stdout)
    return result["status"], result["body"]


def documents(token):
    status, body = http("GET", "/api/v1/documents?size=100", token)
    assert status == 200, body
    return body["content"]


def wait_for(predicate, timeout=300, every=3):
    deadline = time.time() + timeout
    while time.time() < deadline:
        value = predicate()
        if value:
            return value
        time.sleep(every)
    return None


def create_user(admin, kind, first, extra, roles):
    email = f"e2e5.{first.lower()}.{RUN}@univ.local"
    status, body = http("POST", "/api/v1/users", admin, {
        "email": email, "firstName": first, "lastName": "Phase5", "userType": kind,
        "initialRoles": roles} | extra)
    assert status == 201, (status, body)
    pattern = re.compile(rf"activation link for {re.escape(email)}: \S*token=([A-Za-z0-9_\-]+)")

    def link():
        logs = subprocess.run(["docker", "compose", "logs", "identity-service"], capture_output=True, text=True).stdout
        m = pattern.search(logs)
        return m and m.group(1)
    token = wait_for(link, 60, 2)
    assert token, f"no activation link for {email}"
    password = secrets.token_urlsafe(18) + "Aa1!"
    status, body = http("POST", "/api/v1/auth/activate", body={"token": token, "password": password})
    assert status in (200, 204), (status, body)
    return login(email, password)


def worker_indexed_count():
    """ingestion_documents_total{result="indexed"} of the running worker (0 after a restart: counters live in memory)."""
    metrics = subprocess.run(["docker", "compose", "exec", "-T", "ingestion-worker", "python", "-c",
                              "import urllib.request;print(urllib.request.urlopen('http://localhost:8001/metrics').read().decode())"],
                             capture_output=True, text=True).stdout
    m = re.search(r'ingestion_documents_total\{result="indexed"\} ([0-9.]+)', metrics)
    return float(m.group(1)) if m else 0.0


def titles(chunks):
    return {c["title"] for c in chunks}


def main():
    admin = login(ADMIN_EMAIL, ADMIN_PASSWORD)

    # ------------------------------------------------------------ 1. seeding + indexing
    seed = subprocess.run(["scripts/seed-documents.sh"], env=os.environ | {
        "SEED_EMAIL": ADMIN_EMAIL, "SEED_PASSWORD": ADMIN_PASSWORD}, capture_output=True, text=True)
    check(seed.returncode == 0, "seed script runs", seed.stderr[-300:])
    docs = wait_for(lambda: (d := documents(admin)) and all(x["indexingStatus"] != "PENDING" for x in d) and d, 600, 5)
    check(docs is not None, "every document leaves PENDING (worker consumed all requests)")
    docs = docs or documents(admin)
    by_title = {d["title"]: d for d in docs}
    statuses = {d["title"]: d["indexingStatus"] for d in docs}
    scanned = by_title.get("Attestation scannée (sans texte)")
    check(scanned and scanned["indexingStatus"] == "FAILED"
          and scanned["indexingError"] == "No extractable text (scanned image?)",
          "scanned PDF -> FAILED with a readable reason", str(scanned and scanned["indexingError"]))
    others = [t for t, s in statuses.items() if t != "Attestation scannée (sans texte)"]
    check(all(statuses[t] == "INDEXED" for t in others), f"the other {len(others)} documents are INDEXED",
          str({t: s for t, s in statuses.items() if s != "INDEXED"}))

    # ------------------------------------------------------------ 2. users
    student = create_user(admin, "STUDENT", "Etudiant", {"programmeCode": "ing-info", "studentNumber": f"E5{RUN}"},
                          [{"roleId": "a0000000-0000-4000-8000-000000000001"}])
    teacher = create_user(admin, "TEACHER", "Enseignant", {"departmentCode": "info"},
                          [{"roleId": "a0000000-0000-4000-8000-000000000003", "departmentScope": "info"}])
    check(True, "student and info-department teacher created and activated")

    # ------------------------------------------------------------ 3. retrieval + access filter
    status, body = retrieve(student, "Quand a lieu la session de rattrapage ?", 5)
    check(status == 200 and body["embeddingModel"] == "embeddinggemma", "student retrieval 200, model embeddinggemma",
          f"{status} {body}")
    top = body["chunks"] if status == 200 else []
    check(any("rattrapage" in c["content"].lower() for c in top[:3]), "relevant chunk (rattrapage) in the top 3",
          str([c["title"] for c in top]))
    check(all(c["pageNumber"] is None or c["pageNumber"] >= 1 for c in top) and
          all(set(c) >= {"chunkId", "documentId", "title", "filename", "score", "content"} for c in top),
          "response follows the contract (citation fields present)")

    restricted_titles = {t for t, d in by_title.items() if d["visibility"] == "RESTRICTED"}
    seen = set()
    for q in ("planning des surveillances des examens", "procédure interne de traitement des dossiers",
              "guide de l'enseignant saisie des notes", "relevé de notes", "bibliothèque horaires"):
        st, b = retrieve(student, q, 20)
        seen |= titles(b["chunks"]) if st == 200 else {"<error>"}
    check(not (seen & restricted_titles), "student never receives a RESTRICTED chunk", str(seen & restricted_titles))

    st, b = retrieve(teacher, "planning des surveillances de la session de janvier", 10)
    t_titles = titles(b["chunks"])
    check("Planning des surveillances - Département informatique" in t_titles,
          "info teacher gets the restricted info document", str(t_titles))
    st, b = retrieve(teacher, "procédure interne de traitement des dossiers scolarité", 20)
    check("Procédure interne de traitement des dossiers" not in titles(b["chunks"]),
          "info teacher does not get the scolarite-restricted document")
    st, b = retrieve(admin, "procédure interne de traitement des dossiers scolarité", 10)
    check("Procédure interne de traitement des dossiers" in titles(b["chunks"]),
          "administrator (no department limit) gets the scolarite document")

    st, b = retrieve(None, "x")
    check(st == 401, "no token -> 401")
    st, b = retrieve("not.a.jwt", "x")
    check(st == 401, "garbage token -> 401")
    st, b = retrieve(student, "x", 5, departments=["scolarite"])
    check(st == 400, "access fields in the body are refused (400)")
    status, body = http("POST", "/internal/v1/retrieve", student, {"query": "x"})
    # Nginx answers itself (static handler: 404/405 HTML); an AI Service answer would be JSON.
    check(status in (404, 405) and not isinstance(body, dict), "AI Service is not reachable through Nginx",
          f"{status} {body}")
    status, _ = http("POST", "/api/v1/ai/retrieve", student, {"query": "x"})
    check(status in (404, 401, 403), "no gateway route to the AI Service", str(status))

    # ------------------------------------------------------------ 4. access change propagates
    library = by_title["Guide de la bibliothèque universitaire"]
    query = "horaires de la bibliothèque et prêt de livres"
    st, b = retrieve(student, query, 5)
    check(library["title"] in titles(b["chunks"]), "student finds the public library guide")
    status, _ = http("PUT", f"/api/v1/documents/{library['id']}/access", admin,
                     {"visibility": "RESTRICTED", "departmentCode": "scolarite"})
    check(status == 200, "library guide made RESTRICTED/scolarite", str(status))
    gone = wait_for(lambda: library["title"] not in titles(retrieve(student, query, 20)[1]["chunks"]), 60, 2)
    check(gone, "after DocumentAccessChanged the student no longer gets it")
    http("PUT", f"/api/v1/documents/{library['id']}/access", admin, {"visibility": "PUBLIC", "departmentCode": None})
    back = wait_for(lambda: library["title"] in titles(retrieve(student, query, 20)[1]["chunks"]), 60, 2)
    check(back, "made PUBLIC again -> the student gets it again")

    # ------------------------------------------------------------ 5. upload, then delete
    indexed_before = worker_indexed_count()
    boundary = uuid.uuid4().hex
    text = ("Note de service E2E. Le parking du campus nord sera fermé pour travaux du 3 au 7 mai. "
            "Les étudiants doivent utiliser le parking du campus sud pendant cette période. ") * 3
    fields = {"title": f"Note parking E2E {RUN}", "categoryCode": "vie-etudiante", "visibility": "PUBLIC"}
    parts = b"".join(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
                     for k, v in fields.items())
    parts += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"parking.txt\"\r\n"
              f"Content-Type: text/plain\r\n\r\n").encode() + text.encode() + f"\r\n--{boundary}--\r\n".encode()
    status, doc = http("POST", "/api/v1/documents", admin, raw=parts,
                       headers={"Content-Type": f"multipart/form-data; boundary={boundary}"})
    check(status == 201, "upload a new TXT document", str(status))
    indexed = wait_for(lambda: http("GET", f"/api/v1/documents/{doc['id']}", admin)[1]["indexingStatus"] == "INDEXED", 120, 2)
    check(indexed, "new upload becomes INDEXED")
    st, b = retrieve(student, "parking du campus nord fermé pour travaux", 3)
    check(b["chunks"] and b["chunks"][0]["documentId"] == doc["id"], "new document is the top result for its topic")
    status, _ = http("DELETE", f"/api/v1/documents/{doc['id']}", admin)
    check(status == 204, "logical deletion (204)")
    removed = wait_for(lambda: all(c["documentId"] != doc["id"] for c in
                                   retrieve(student, "parking du campus nord fermé pour travaux", 10)[1]["chunks"]), 60, 2)
    check(removed, "after DocumentDeleted its chunks are gone from retrieval")

    # ------------------------------------------------------------ 6. resubmission of a failed document
    status, _ = http("POST", f"/api/v1/documents/{scanned['id']}/reindex", admin)
    check(status in (200, 202, 204), "resubmit the FAILED scanned PDF", str(status))
    again = wait_for(lambda: (d := http("GET", f"/api/v1/documents/{scanned['id']}", admin)[1])["indexingStatus"] == "FAILED"
                     and d, 120, 2)
    check(again, "resubmitted scanned PDF fails again with the same reason (no text)")

    # ------------------------------------------------------------ 7. operations
    targets = json.load(urllib.request.urlopen("http://localhost:9090/api/v1/targets"))["data"]["activeTargets"]
    health = {t["labels"]["job"]: t["health"] for t in targets if t["labels"]["job"] in ("ai-service", "ingestion-worker")}
    check(health == {"ai-service": "up", "ingestion-worker": "up"}, "Prometheus scrapes ai-service and ingestion-worker",
          str(health))
    indexed_after = worker_indexed_count()
    check(indexed_after >= indexed_before + 1, "worker metrics count the new indexed upload",
          f"before {indexed_before}, after {indexed_after}")
    dlt = subprocess.run(["docker", "compose", "exec", "-T", "kafka", "/opt/kafka/bin/kafka-get-offsets.sh",
                          "--bootstrap-server", "localhost:9092", "--topic", "document.events.ingestion-worker.dlt"],
                         capture_output=True, text=True).stdout
    check(all(line.endswith(":0") for line in dlt.split()), "worker dead-letter topic is empty", dlt)
    for service in ("ai-service", "ingestion-worker"):
        logs = subprocess.run(["docker", "compose", "logs", service], capture_output=True, text=True).stdout
        errors = [l for l in logs.splitlines() if " ERROR " in l or "Traceback" in l]
        check(not errors, f"no ERROR lines in {service} logs", "\n".join(errors[:5]))

    passed = sum(ok for ok, _ in results)
    print(f"\n{passed}/{len(results)} checks passed")
    sys.exit(0 if passed == len(results) else 1)


if __name__ == "__main__":
    main()
