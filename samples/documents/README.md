# Sample documents

Fictional documents of a made-up **"Université Exemple"**, in French, for development and demos.
They are **not** part of the Document Service: they are uploaded through the normal API by
`scripts/seed-documents.sh`, exactly like real documents.

| Folder (category) | Documents |
|---|---|
| `reglements/` | exam regulations (PDF), campus life charter (DOCX) |
| `examens-calendrier/` | academic calendar (PDF), re-sit rules (DOCX), exam supervision plan (TXT, **restricted `info`**) |
| `inscription-procedures/` | re-enrolment (PDF), transcript request (TXT), internal file handling (DOCX, **restricted `scolarite`**) |
| `formations/` | engineering programme (PDF), data science master (DOCX), applied maths licence (PDF), teacher guide (TXT, **restricted `info`**) |
| `vie-etudiante/` | library guide (TXT in **Windows-1252**, not UTF-8), grants (PDF), housing (DOCX) |
| `formulaires/` | leave-of-absence form (DOCX), grade complaint form (PDF), `attestation-scannee.pdf` |

What they are good for:
- **Access rules:** 3 restricted documents (departments `scolarite` and `info`), the rest public.
- **File handling:** a mix of PDF, DOCX and TXT, including a non-UTF-8 text file.
- **Phase 5 indexing:** `attestation-scannee.pdf` contains only an image (no text): indexing should
  fail with `DocumentProcessingFailed`, and staff can resubmit it.
- **Phase 6 assistant:** facts are consistent across documents (e.g. re-sit allowed for a module
  grade between 5 and 10, capped at 10 after the re-sit; re-sit session 5-16 July 2027), so answers
  can be checked.

## Regenerate

```bash
python3 samples/documents/generate_samples.py     # standard library only; output is identical each run
```
Text lives in `content.py`; `manifest.csv` is generated from it.

## Upload

With the platform running (`docker compose up -d`) and an account holding `document:upload`
(for example the bootstrap administrator):
```bash
SEED_EMAIL=admin@univ.local scripts/seed-documents.sh             # asks for the password
```
Re-running skips documents whose title already exists.

## Your own documents

Put the files in any folder with a `manifest.csv` in the same format
(`file;title;category;visibility;department;description`) and run
`scripts/seed-documents.sh /path/to/folder`. Or upload them one by one through the API
(later the Angular app). No code change is needed.
