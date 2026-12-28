#!/usr/bin/env python3
"""Self-contained tests for the offline PDF outline companion."""
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pdf_outline  # noqa: E402


def make_pdf(path: Path, count: int = 5, with_outline: bool = False):
    from pypdf import PdfWriter
    from pypdf.generic import RectangleObject

    writer = PdfWriter()
    for i in range(count):
        page = writer.add_blank_page(width=300, height=400)
        page.mediabox = RectangleObject([0, 0, 300, 400])
    if with_outline:
        old = writer.add_outline_item("旧目录", 0)
        writer.add_outline_item("旧子项", 1, parent=old)
    with open(path, "wb") as stream:
        writer.write(stream)


def outline_shape(path: Path):
    from pypdf import PdfReader
    reader = PdfReader(str(path))
    result = []

    def walk(items, level=0):
        for item in items:
            if isinstance(item, list):
                walk(item, level + 1)
            else:
                result.append((str(item.title), reader.get_destination_page_number(item) + 1, level))

    walk(reader.outline)
    return result, len(reader.pages)


class PdfOutlineTest(unittest.TestCase):
    def test_extract_nested_outline_to_toc_json(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            pdf = root / "source.pdf"
            make_pdf(pdf, 5)
            from pypdf import PdfReader, PdfWriter
            reader = PdfReader(str(pdf))
            writer = PdfWriter(clone_from=reader)
            first = writer.add_outline_item("第一章", 0)
            writer.add_outline_item("1.1 背景", 1, parent=first)
            second = writer.add_outline_item("第二章", 2)
            subsection = writer.add_outline_item("2.1 方法", 3, parent=second)
            writer.add_outline_item("2.1.1 细节", 3, parent=subsection)
            out = root / "with-toc.pdf"
            with open(out, "wb") as stream:
                writer.write(stream)
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("pdf_outline.py")),
                                     "extract", str(out), "-o", str(root / "toc.json")],
                                    capture_output=True, text=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
            data = json.loads((root / "toc.json").read_text(encoding="utf-8"))
            self.assertEqual("snoteplus-toc", data["format"])
            self.assertEqual(1, data["version"])
            self.assertEqual(["第一章", "1.1 背景", "第二章", "2.1 方法", "2.1.1 细节"],
                             [e["title"] for e in data["entries"]])
            self.assertEqual([1, 2, 3, 4, 4], [e["pageNumber"] for e in data["entries"]])
            self.assertEqual([0, 1, 0, 1, 2], [e["level"] for e in data["entries"]])

    def test_apply_snoteplus_outline_and_validate_bookmarks(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            pdf = root / "plain.pdf"
            make_pdf(pdf, 4)
            backup = {
                "format": "snoteplus-outline", "version": 1, "noteId": "note-1", "pageCount": 5,
                "entries": [
                    {"title": "导论", "pageId": "p1", "pageNumber": 1, "level": 0, "collapsed": False},
                    {"title": "细节", "pageId": "p2", "pageNumber": 2, "level": 1, "collapsed": False},
                    {"title": "丢失页", "pageId": "x", "pageNumber": -1, "level": 1, "collapsed": False},
                    {"title": "越界", "pageId": "x", "pageNumber": 99, "level": 0, "collapsed": False},
                    {"title": "结论", "pageId": "p4", "pageNumber": 4, "level": 0, "collapsed": True},
                ],
            }
            outline = root / "outline.json"
            outline.write_text(json.dumps(backup, ensure_ascii=False), encoding="utf-8")
            out = root / "bookmarked.pdf"
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("pdf_outline.py")),
                                     "apply-snoteplus", str(pdf), str(outline), "-o", str(out)],
                                    capture_output=True, text=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
            shape, pages = outline_shape(out)
            self.assertEqual(4, pages)
            self.assertEqual([("导论", 1, 0), ("细节", 2, 1), ("结论", 4, 0)], shape)
            self.assertIn("2 unresolved", result.stdout)

    def test_apply_toc_and_replace_existing_outline(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            pdf = root / "with-old.pdf"
            make_pdf(pdf, 3, with_outline=True)
            toc = root / "toc.json"
            toc.write_text(json.dumps({
                "format": "snoteplus-toc", "version": 1,
                "entries": [
                    {"title": "A", "pageNumber": 1, "level": 0},
                    {"title": "A.1", "pageNumber": 2, "level": 1},
                    {"title": "B", "pageNumber": 3, "level": 0},
                ],
            }, ensure_ascii=False), encoding="utf-8")
            out = root / "new.pdf"
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("pdf_outline.py")),
                                     "apply-snoteplus", str(pdf), str(toc), "-o", str(out),
                                     "--replace-outline"],
                                    capture_output=True, text=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
            shape, _ = outline_shape(out)
            self.assertEqual([("A", 1, 0), ("A.1", 2, 1), ("B", 3, 0)], shape)
            # Existing bookmarks are retained unless replacement is requested.
            appended = root / "appended.pdf"
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("pdf_outline.py")),
                                     "apply-snoteplus", str(pdf), str(toc), "-o", str(appended)],
                                    capture_output=True, text=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
            shape, _ = outline_shape(appended)
            self.assertIn(("旧目录", 1, 0), shape)
            self.assertIn(("A", 1, 0), shape)

    def test_rejects_bad_inputs_without_clobbering(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            pdf = root / "plain.pdf"
            make_pdf(pdf, 2)
            existing = root / "existing.pdf"
            existing.write_bytes(b"keep")
            bad = root / "bad.json"
            bad.write_text("not json", encoding="utf-8")
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("pdf_outline.py")),
                                     "apply-snoteplus", str(pdf), str(bad), "-o", str(existing)],
                                    capture_output=True, text=True, check=False)
            self.assertNotEqual(0, result.returncode)
            self.assertEqual(b"keep", existing.read_bytes())
            self.assertEqual(120, len(pdf_outline.clean_title("x" * 300)))
            with self.assertRaises(ValueError):
                pdf_outline.normalize_entries([])
            with self.assertRaises(ValueError):
                pdf_outline.normalize_entries([("x", 1, 0)] * (pdf_outline.MAX_ENTRIES + 1))


if __name__ == "__main__":
    unittest.main(verbosity=2)
