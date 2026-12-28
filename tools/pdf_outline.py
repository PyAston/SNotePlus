#!/usr/bin/env python3
"""PDF TOC bridge for SNotePlus.

This offline companion does not read Samsung Notes internals. It works only with
PDF files the user explicitly selects:

  extract         PDF bookmarks -> snoteplus-toc JSON (importable by the extension)
  apply-snoteplus one exported PDF + SNotePlus outline JSON -> PDF with bookmarks
  inspect         print a PDF's outline

Only titles, one-based page numbers and hierarchy levels are exported. The
Android extension maps page numbers to stable note page IDs on import.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import sys
import tempfile
from pathlib import Path

MAX_ENTRIES = 500
MAX_LEVEL = 7
MAX_TITLE = 120
MAX_PAGES = 1_000_000
TOC_FORMAT = "snoteplus-toc"
OUTLINE_FORMAT = "snoteplus-outline"


def _pypdf():
    try:
        import pypdf  # noqa: F401
        from pypdf import PdfReader, PdfWriter
    except ImportError as exc:  # pragma: no cover - exercised only without dependency
        raise SystemExit("pypdf is required: python -m pip install 'pypdf==6.21.4'") from exc
    return PdfReader, PdfWriter


def clean_title(value) -> str:
    text = str(value or "")
    text = re.sub(r"\s+", " ", text).strip()
    if len(text) > MAX_TITLE:
        text = text[: MAX_TITLE - 1] + "…"
    return text


def normalize_entries(raw):
    if not raw:
        raise ValueError("No usable outline entries with page destinations")
    if len(raw) > MAX_ENTRIES:
        raise ValueError(f"PDF outline has {len(raw)} entries; limit is {MAX_ENTRIES}")
    min_level = min(entry[2] for entry in raw)
    result = []
    previous = -1
    for title, page, level in raw:
        normalized = max(0, min(level - min_level, MAX_LEVEL))
        normalized = min(normalized, previous + 1)
        result.append({"title": title, "pageNumber": page, "level": normalized})
        previous = normalized
    return result


def extract_entries(reader):
    entries = []

    def walk(items, level):
        if level > 64:
            raise ValueError("PDF outline is too deeply nested")
        for item in items:
            if isinstance(item, list):
                walk(item, level + 1)
                continue
            title = getattr(item, "title", None)
            if title is None and hasattr(item, "get"):
                title = item.get("/Title")
            title = clean_title(title)
            if not title:
                continue
            try:
                page = reader.get_destination_page_number(item) + 1
            except Exception:
                page = 0
            if page < 1 or page > len(reader.pages):
                continue
            entries.append((title, page, level))

    walk(reader.outline, 0)
    return normalize_entries(entries)


def read_outline_document(path: Path):
    data = json.loads(path.read_text(encoding="utf-8-sig"))
    if not isinstance(data, dict):
        raise ValueError("Outline JSON must be an object")
    fmt = data.get("format")
    if fmt == TOC_FORMAT:
        entries = data.get("entries")
        if not isinstance(entries, list):
            raise ValueError("TOC entries must be an array")
        if data.get("version") != 1:
            raise ValueError("Unsupported TOC version")
        raw = []
        for item in entries:
            if not isinstance(item, dict):
                raise ValueError("Invalid TOC entry")
            title = clean_title(item.get("title"))
            page = item.get("pageNumber")
            level = item.get("level", 0)
            if not title or not isinstance(page, int) or isinstance(page, bool) or page < 1:
                raise ValueError("Invalid TOC title/page")
            if not isinstance(level, int) or isinstance(level, bool) or level < 0 or level > 64:
                raise ValueError("Invalid TOC level")
            raw.append((title, page, level))
        return normalize_entries(raw)
    if fmt == OUTLINE_FORMAT:
        entries = data.get("entries")
        if not isinstance(entries, list):
            raise ValueError("Outline entries must be an array")
        if data.get("version") != 1 or not isinstance(data.get("noteId"), str):
            raise ValueError("Unsupported SNotePlus outline backup")
        if len(entries) > MAX_ENTRIES:
            raise ValueError("Outline has too many entries")
        raw = []
        for item in entries:
            if not isinstance(item, dict):
                raise ValueError("Invalid outline entry")
            title = clean_title(item.get("title"))
            page = item.get("pageNumber")
            level = item.get("level", 0)
            if not title:
                raise ValueError("Empty outline title")
            if not isinstance(level, int) or isinstance(level, bool) or level < 0 or level > MAX_LEVEL:
                raise ValueError("Invalid outline level")
            # -1 means the extension could not resolve the anchor (deleted page).
            if not isinstance(page, int) or isinstance(page, bool):
                raise ValueError("Invalid outline page number")
            raw.append((title, page, level))
        return normalize_entries(raw)
    raise ValueError("Unsupported JSON format (expected snoteplus-toc or snoteplus-outline)")


def read_pdf(path: Path):
    PdfReader, _ = _pypdf()
    reader = PdfReader(str(path))
    if reader.is_encrypted:
        # An empty user password is common for readable PDFs; never guess others.
        if reader.decrypt("") == 0:
            raise ValueError("Encrypted PDF requires a password; decrypt it first")
    if len(reader.pages) > MAX_PAGES:
        raise ValueError("PDF has too many pages")
    return reader


def atomic_write_json(path: Path, payload, force: bool):
    if path.exists() and not force:
        raise FileExistsError(f"{path} exists; pass --force to overwrite")
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(payload, ensure_ascii=False, indent=2) + "\n"
    fd, temp = tempfile.mkstemp(prefix=path.name + ".", suffix=".tmp", dir=str(path.parent))
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as stream:
            stream.write(text)
        os.replace(temp, path)
    finally:
        if os.path.exists(temp):
            os.unlink(temp)


def command_extract(args):
    reader = read_pdf(Path(args.input))
    entries = extract_entries(reader)
    payload = {"format": TOC_FORMAT, "version": 1, "entries": entries}
    output = Path(args.output) if args.output else Path(args.input).with_suffix(".toc.json")
    atomic_write_json(output, payload, args.force)
    print(f"Extracted {len(entries)} entries -> {output}")
    return 0


def command_inspect(args):
    reader = read_pdf(Path(args.input))
    try:
        entries = extract_entries(reader)
    except ValueError as exc:
        print(f"No outline: {exc}")
        return 0
    for entry in entries:
        print(f"{'  ' * entry['level']}{entry['title']} -> page {entry['pageNumber']}")
    print(f"{len(entries)} entries, {len(reader.pages)} pages")
    return 0


def command_apply(args):
    PdfReader, PdfWriter = _pypdf()
    source = Path(args.input)
    reader = read_pdf(source)
    entries = read_outline_document(Path(args.outline))
    output = Path(args.output) if args.output else source.with_name(source.stem + ".bookmarked.pdf")
    existed = output.exists()
    if existed and not args.force:
        raise FileExistsError(f"{output} exists; pass --force to overwrite")
    if output.resolve() == source.resolve() and existed and not args.force:
        raise FileExistsError("Refusing to overwrite the input PDF without --force")
    writer = PdfWriter(clone_from=reader)
    if args.replace_outline:
        writer._root_object.pop("/Outlines", None)
    stack = []
    added = 0
    skipped = 0
    for entry in entries:
        page = entry["pageNumber"]
        if page < 1 or page > len(reader.pages):
            skipped += 1
            continue
        level = entry["level"]
        target_level = min(level, len(stack))
        parent = stack[target_level - 1] if target_level > 0 else None
        item = writer.add_outline_item(entry["title"], page - 1, parent=parent)
        stack = stack[:target_level] + [item]
        added += 1
    if added == 0:
        raise ValueError("No outline entry resolves to a page in this PDF")
    try:
        writer._root_object["/PageMode"] = "/UseOutlines"
    except Exception:
        pass
    output.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(prefix=output.name + ".", suffix=".tmp", dir=str(output.parent))
    os.close(fd)
    try:
        with open(temp, "wb") as stream:
            writer.write(stream)
        # Reopen before publishing so a corrupt result never replaces an existing file.
        check = PdfReader(temp)
        if len(check.pages) != len(reader.pages):
            raise ValueError("Output page count changed unexpectedly")
        check_outline = check.outline
        if not check_outline:
            raise ValueError("Bookmarks were not written")
        os.replace(temp, output)
    finally:
        if os.path.exists(temp):
            os.unlink(temp)
    print(f"Added {added} bookmarks ({skipped} unresolved) -> {output}")
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    extract = sub.add_parser("extract", help="extract PDF bookmarks as snoteplus-toc JSON")
    extract.add_argument("input")
    extract.add_argument("-o", "--output")
    extract.add_argument("--force", action="store_true")
    extract.set_defaults(func=command_extract)
    inspect = sub.add_parser("inspect", help="print PDF bookmarks and page numbers")
    inspect.add_argument("input")
    inspect.set_defaults(func=command_inspect)
    apply = sub.add_parser("apply-snoteplus", help="add SNotePlus outline JSON as PDF bookmarks")
    apply.add_argument("input", help="PDF exported from Samsung Notes (or any PDF)")
    apply.add_argument("outline", help="SNotePlus outline backup JSON or snoteplus-toc JSON")
    apply.add_argument("-o", "--output")
    apply.add_argument("--force", action="store_true")
    apply.add_argument("--replace-outline", action="store_true",
                       help="drop existing PDF bookmarks before adding the supplied outline")
    apply.set_defaults(func=command_apply)
    args = parser.parse_args(argv)
    try:
        return args.func(args)
    except (OSError, ValueError, KeyError) as exc:
        print(f"pdf_outline: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
