#!/usr/bin/env python3
"""
Generates the sample documents (PDF, DOCX, TXT) and manifest.csv from content.py.

Standard library only, so it runs anywhere:  python3 samples/documents/generate_samples.py
The output is deterministic (fixed dates and seeds), so re-running it changes nothing.

The Document Service knows nothing about these files: scripts/seed-documents.sh uploads them
through the normal API, exactly like real documents.
"""

import csv
import random
import zlib
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

from content import DOCUMENTS, NOTICE, SCANNED, UNIVERSITY

ROOT = Path(__file__).resolve().parent
FIXED_DATE = "2026-12-08T00:00:00Z"
ZIP_DATE = (2026, 12, 8, 0, 0, 0)


# ---------------------------------------------------------------------------------------- TXT

def write_txt(path, doc):
    lines = [doc["title"], "=" * len(doc["title"]), UNIVERSITY, NOTICE, ""]
    for kind, text in doc["blocks"]:
        if kind == "h":
            lines += ["", text, "-" * len(text)]
        elif kind == "li":
            lines.append("- " + text)
        else:
            lines += [text, ""]
    # Real files are not always UTF-8: some samples use Windows-1252 on purpose.
    path.write_bytes(("\r\n".join(lines) + "\r\n").encode(doc.get("encoding", "utf-8")))


# ---------------------------------------------------------------------------------------- DOCX

DOCX_CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>"""

DOCX_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""

DOCX_DOCUMENT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

DOCX_STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults>
<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:pPr><w:spacing w:after="120"/></w:pPr></w:style>
<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="36"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:pPr><w:spacing w:before="240"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/><w:basedOn w:val="Normal"/><w:pPr><w:ind w:left="360"/></w:pPr></w:style>
</w:styles>"""


def docx_paragraph(text, style=None, prefix=""):
    ppr = f'<w:pPr><w:pStyle w:val="{style}"/></w:pPr>' if style else ""
    return f'<w:p>{ppr}<w:r><w:t xml:space="preserve">{escape(prefix + text)}</w:t></w:r></w:p>'


def write_docx(path, doc):
    body = [docx_paragraph(doc["title"], "Title"), docx_paragraph(UNIVERSITY), docx_paragraph(NOTICE)]
    for kind, text in doc["blocks"]:
        if kind == "h":
            body.append(docx_paragraph(text, "Heading1"))
        elif kind == "li":
            body.append(docx_paragraph(text, "ListParagraph", "• "))
        else:
            body.append(docx_paragraph(text))
    document = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>'
                + "".join(body) + "</w:body></w:document>")
    core = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
            '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"'
            ' xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/"'
            ' xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">'
            f'<dc:title>{escape(doc["title"])}</dc:title><dc:creator>{UNIVERSITY}</dc:creator>'
            f'<dcterms:created xsi:type="dcterms:W3CDTF">{FIXED_DATE}</dcterms:created>'
            '</cp:coreProperties>')
    parts = [("[Content_Types].xml", DOCX_CONTENT_TYPES), ("_rels/.rels", DOCX_RELS),
             ("word/document.xml", document), ("word/_rels/document.xml.rels", DOCX_DOCUMENT_RELS),
             ("word/styles.xml", DOCX_STYLES), ("docProps/core.xml", core)]
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in parts:
            archive.writestr(zipfile.ZipInfo(name, ZIP_DATE), data)


# ---------------------------------------------------------------------------------------- PDF

PAGE_W, PAGE_H, MARGIN = 595, 842, 56          # A4 in points
STYLES = {"title": ("F2", 16, 22), "h": ("F2", 12, 18), "p": ("F1", 10.5, 14), "small": ("F1", 9, 12)}


def pdf_text(text):
    """A PDF string literal in WinAnsiEncoding (covers French accents, œ, «, », €)."""
    raw = text.replace("’", "'").encode("cp1252")
    return b"(" + raw.replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)") + b")"


def wrap(text, font_size, indent=0):
    """Greedy wrap; Helvetica averages about 0.5 em per character for this kind of text."""
    width = PAGE_W - 2 * MARGIN - indent
    max_chars = int(width / (font_size * 0.5))
    lines, line = [], ""
    for word in text.split():
        if line and len(line) + 1 + len(word) > max_chars:
            lines.append(line)
            line = word
        else:
            line = f"{line} {word}" if line else word
    return lines + ([line] if line else [])


def layout(doc):
    """Turns the blocks into pages of (font, size, x, y, text) lines."""
    items = [("title", doc["title"], 0), ("small", UNIVERSITY, 0), ("small", NOTICE, 0)]
    for kind, text in doc["blocks"]:
        items.append(("h", text, 0) if kind == "h" else ("p", ("• " + text) if kind == "li" else text,
                                                          12 if kind == "li" else 0))
    pages, page, y = [], [], PAGE_H - MARGIN
    for style, text, indent in items:
        font, size, leading = STYLES[style]
        if style == "h":
            y -= 6
        for line in wrap(text, size, indent):
            if y < MARGIN + leading:
                pages.append(page)
                page, y = [], PAGE_H - MARGIN
            page.append((font, size, MARGIN + indent, y, line))
            y -= leading
        y -= 4
    return pages + [page]


def pdf_document(page_streams, title, resources):
    """Assembles a PDF from content streams: catalog, pages, fonts, xref, trailer."""
    objects = []

    def add(body):
        objects.append(body)
        return len(objects)

    catalog = add(None)
    pages_id = add(None)
    font_regular = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    font_bold = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
    extra = {name: add(body) for name, body in resources.items()}
    xobjects = "".join(f"/{name} {ref} 0 R " for name, ref in extra.items())
    resource_dict = (f"<< /Font << /F1 {font_regular} 0 R /F2 {font_bold} 0 R >>"
                     + (f" /XObject << {xobjects}>>" if extra else "") + " >>")
    kids = []
    for stream in page_streams:
        compressed = zlib.compress(stream, 9)
        content = add(b"<< /Length %d /Filter /FlateDecode >>\nstream\n" % len(compressed) + compressed
                      + b"\nendstream")
        kids.append(add((f"<< /Type /Page /Parent {pages_id} 0 R /MediaBox [0 0 {PAGE_W} {PAGE_H}] "
                         f"/Resources {resource_dict} /Contents {content} 0 R >>").encode()))
    objects[catalog - 1] = f"<< /Type /Catalog /Pages {pages_id} 0 R >>".encode()
    objects[pages_id - 1] = (f"<< /Type /Pages /Kids [{' '.join(f'{k} 0 R' for k in kids)}] "
                             f"/Count {len(kids)} >>").encode()
    title_hex = ("FEFF" + title.encode("utf-16-be").hex().upper()).encode()
    info = add(b"<< /Title <" + title_hex + b"> /Producer (generate_samples.py) /CreationDate (D:20261208000000Z) >>")

    out = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for number, body in enumerate(objects, start=1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % number + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
    out += b"".join(b"%010d 00000 n \n" % offset for offset in offsets)
    out += (b"trailer\n<< /Size %d /Root %d 0 R /Info %d 0 R >>\nstartxref\n%d\n%%%%EOF\n"
            % (len(objects) + 1, catalog, info, xref))
    return bytes(out)


def write_pdf(path, doc):
    streams = []
    pages = layout(doc)
    for number, page in enumerate(pages, start=1):
        ops = [b"BT"]
        for font, size, x, y, text in page:
            ops.append(b"/%s %s Tf 1 0 0 1 %d %d Tm " % (font.encode(), str(size).encode(), x, y) + pdf_text(text) + b" Tj")
        ops.append(b"/F1 8 Tf 1 0 0 1 %d 30 Tm " % (PAGE_W // 2 - 20) + pdf_text(f"Page {number} / {len(pages)}") + b" Tj")
        ops.append(b"ET")
        streams.append(b"\n".join(ops))
    path.write_bytes(pdf_document(streams, doc["title"], {}))


def write_scanned_pdf(path, doc):
    """One page holding only a grey 'scan' image: blocks that look like text lines, no text at all."""
    width, height = 420, 594
    rng = random.Random(42)
    pixels = bytearray()
    for y in range(height):
        for x in range(width):
            value = 235 + rng.randint(-12, 12)                    # paper noise
            in_line = 80 <= y < 540 and (y - 80) % 22 < 9 and 40 <= x < 380 - ((y // 22) % 4) * 40
            if in_line and rng.random() < 0.55:
                value = rng.randint(30, 90)                       # "ink"
            pixels.append(max(0, min(255, value)))
    data = zlib.compress(bytes(pixels), 9)
    image = (b"<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace /DeviceGray "
             b"/BitsPerComponent 8 /Filter /FlateDecode /Length %d >>\nstream\n" % (width, height, len(data))
             + data + b"\nendstream")
    stream = b"q %d 0 0 %d %d %d cm /Im1 Do Q" % (PAGE_W - 2 * MARGIN, PAGE_H - 2 * MARGIN, MARGIN, MARGIN)
    path.write_bytes(pdf_document([stream], doc["title"], {"Im1": image}))


# ---------------------------------------------------------------------------------------- main

WRITERS = {".txt": write_txt, ".docx": write_docx, ".pdf": write_pdf}


def main():
    rows = []
    for doc in DOCUMENTS + [SCANNED]:
        path = ROOT / doc["file"]
        path.parent.mkdir(parents=True, exist_ok=True)
        if doc is SCANNED:
            write_scanned_pdf(path, doc)
        else:
            WRITERS[path.suffix](path, doc)
        rows.append([doc["file"], doc["title"], doc["category"], doc["visibility"], doc["department"] or "",
                     doc["description"]])
        print(f"  {doc['file']}  ({path.stat().st_size} bytes)")
    with open(ROOT / "manifest.csv", "w", newline="", encoding="utf-8") as manifest:
        writer = csv.writer(manifest, delimiter=";", lineterminator="\n")
        writer.writerow(["file", "title", "category", "visibility", "department", "description"])
        writer.writerows(rows)
    print(f"{len(rows)} documents + manifest.csv written to {ROOT}")


if __name__ == "__main__":
    main()
