#!/usr/bin/env bash
# Uploads a folder of documents through the public API, exactly like a staff member would.
# The Document Service has no special knowledge of these files: real documents work the same way.
#
# Usage:
#   scripts/seed-documents.sh [folder]          # default: samples/documents
#
# The folder needs a manifest.csv (separator ';', header line, UTF-8):
#   file;title;category;visibility;department;description
#   reglements/reglement-des-examens.pdf;Règlement des examens;reglements;PUBLIC;;Organisation des sessions
# - file:       path relative to the folder (PDF, DOCX or TXT, max 20 MB)
# - category:   an existing category code (GET /api/v1/documents/categories)
# - visibility: PUBLIC or RESTRICTED; department: a department code or empty
# Values must not contain ';'.
#
# Environment:
#   API_URL        default http://localhost (Nginx)
#   SEED_EMAIL     account with document:upload (e.g. the bootstrap administrator)
#   SEED_PASSWORD  asked for when not set
#
# Documents whose exact title already exists are skipped, so the script can be re-run.
set -euo pipefail

FOLDER="${1:-samples/documents}"
API_URL="${API_URL:-http://localhost}"
MANIFEST="$FOLDER/manifest.csv"

command -v curl >/dev/null || { echo "curl is required" >&2; exit 1; }
[[ -f "$MANIFEST" ]] || { echo "No manifest.csv in $FOLDER" >&2; exit 1; }

SEED_EMAIL="${SEED_EMAIL:-}"
if [[ -z "$SEED_EMAIL" ]]; then
  read -rp "Email of an account with document:upload: " SEED_EMAIL
fi
if [[ -z "${SEED_PASSWORD:-}" ]]; then
  read -rsp "Password for $SEED_EMAIL: " SEED_PASSWORD; echo
fi

# --------------------------------------------------------------------------- sign in
login_body=$(printf '{"email":"%s","password":"%s"}' "$SEED_EMAIL" "${SEED_PASSWORD//\"/\\\"}")
login_response=$(curl -sS -X POST "$API_URL/api/v1/auth/login" -H 'Content-Type: application/json' \
  --data-binary "$login_body" -w '\n%{http_code}')
login_status="${login_response##*$'\n'}"
if [[ "$login_status" != "200" ]]; then
  echo "Sign-in failed (HTTP $login_status): ${login_response%$'\n'*}" >&2
  exit 1
fi
TOKEN=$(sed -n 's/.*"accessToken":"\([^"]*\)".*/\1/p' <<<"${login_response%$'\n'*}")
AUTH="Authorization: Bearer $TOKEN"
echo "Signed in as $SEED_EMAIL; uploading from $FOLDER to $API_URL"

# --------------------------------------------------------------------------- upload
uploaded=0; skipped=0; failed=0
while IFS=';' read -r file title category visibility department description || [[ -n "$file" ]]; do
  description="${description%$'\r'}"
  [[ -z "$file" ]] && continue
  path="$FOLDER/$file"
  if [[ ! -f "$path" ]]; then
    echo "  MISSING  $file"; failed=$((failed + 1)); continue
  fi

  existing=$(curl -sS -G "$API_URL/api/v1/documents" -H "$AUTH" --data-urlencode "q=$title" --data-urlencode "size=100")
  if grep -qF "\"title\":\"$title\"" <<<"$existing"; then
    echo "  SKIPPED  $file (a document with this title exists)"; skipped=$((skipped + 1)); continue
  fi

  form=(-F "file=@$path" --form-string "title=$title" --form-string "categoryCode=$category"
        --form-string "visibility=$visibility" --form-string "description=$description")
  [[ -n "$department" ]] && form+=(--form-string "departmentCode=$department")
  response=$(curl -sS -X POST "$API_URL/api/v1/documents" -H "$AUTH" "${form[@]}" -w '\n%{http_code}')
  status="${response##*$'\n'}"
  if [[ "$status" == "201" ]]; then
    id=$(sed -n 's/^{"id":"\([^"]*\)".*/\1/p' <<<"${response%$'\n'*}")
    echo "  UPLOADED $file -> $id"; uploaded=$((uploaded + 1))
  else
    echo "  FAILED   $file (HTTP $status): ${response%$'\n'*}"; failed=$((failed + 1))
  fi
done < <(tail -n +2 "$MANIFEST")

echo "Done: $uploaded uploaded, $skipped skipped, $failed failed."
[[ "$failed" -eq 0 ]]
