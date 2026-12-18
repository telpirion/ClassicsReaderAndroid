"""Unit tests for the offline Classics Reader content pipeline."""

from __future__ import annotations

import gzip
import json
import pathlib
import sqlite3
import tempfile
import unittest
import zipfile

from beta_code import beta_code_to_nfc, compute_prefix3, count_non_nfc_chars, normalize_headword, to_nfc
from build_all import write_catalogs
from build_dictionaries import build_dictionary_db
from build_epubs import convert_work_xml
from build_grammars import convert_grammar
from epub_writer import EpubMetadata
from validate_outputs import validate_dictionary, validate_epub
from works_catalog import WorkSpec


class BetaCodeTest(unittest.TestCase):
    def test_single_codepoint_nfc_and_capital_orders(self) -> None:
        # Both Perseus *( / h and Lewis *h(/ map to U+1F2D (Ἥ).
        self.assertEqual("\u1f2d", beta_code_to_nfc("*(/h"))
        self.assertEqual("\u1f2d", beta_code_to_nfc("*h(/"))
        self.assertEqual("\u1f25", beta_code_to_nfc("h(/"))
        self.assertEqual(1, len(beta_code_to_nfc("h(/")))
        # Bare acute normalizes to NFC tonos (U+03AC), not oxia (U+1F71).
        self.assertEqual("\u03ac", beta_code_to_nfc("a/"))
        self.assertEqual("\u0386", beta_code_to_nfc("*/a"))
        self.assertEqual(0, count_non_nfc_chars(beta_code_to_nfc("a/ e/ h/ i/ o/ u/ w/")))
        # Iota subscript + breathing + acute -> single precomposed code point.
        self.assertEqual("\u1f85", beta_code_to_nfc("a(/|"))
        self.assertEqual(1, len(beta_code_to_nfc("a(/|")))

    def test_final_sigma_and_homonym_digits(self) -> None:
        self.assertEqual("λόγος", beta_code_to_nfc("lo/gos"))
        self.assertEqual("ἁμός1", beta_code_to_nfc("a(mo/s1"))
        self.assertEqual("ἁμός2", beta_code_to_nfc("a(mo/s2"))
        self.assertEqual("δύσ-", beta_code_to_nfc("du/s-"))
        self.assertEqual("δυσ-", beta_code_to_nfc("dus-"))
        self.assertEqual("θεοῖσιν·", beta_code_to_nfc("qeoi=sin:"))
        self.assertEqual("ἄατος", beta_code_to_nfc("a)/atos"))
        self.assertEqual("ϝάναξ", beta_code_to_nfc("va/nac"))
        # TLG Greek numeral signs (U+0374 normalizes to U+02B9 in NFC; U+0375 aristeri keraia) keep sigma medial.
        self.assertEqual("ζ\u02b9", beta_code_to_nfc("z#"))
        self.assertEqual("σ\u02b9", beta_code_to_nfc("s#"))
        self.assertEqual("\u0375ζ", beta_code_to_nfc("#22z"))
        self.assertEqual("\u0375ψ", beta_code_to_nfc("#22 y"))
        self.assertEqual("\u0375σ", beta_code_to_nfc("#22s"))

    def test_macron_breve_and_normalization(self) -> None:
        self.assertEqual("ᾱ", beta_code_to_nfc("a_"))
        self.assertEqual("ᾰ", beta_code_to_nfc("a^"))
        # Macron + acute has no single precomposed Unicode code point (2 code points in NFC).
        self.assertEqual("ᾱ́", to_nfc(beta_code_to_nfc("a_/")))
        self.assertEqual("ααατοσ", normalize_headword("ἀάᾱτος1", is_greek=True))
        self.assertEqual("abdico", normalize_headword("abdīcō2", is_greek=False))
        self.assertEqual(("Α", "ααα"), compute_prefix3("ααατοσ"))
        self.assertEqual(("A", "abd"), compute_prefix3("abdico"))
        self.assertEqual(("A", "a"), compute_prefix3("a"))


class PipelineBuildTest(unittest.TestCase):
    def test_dictionary_build_and_toc_prefix(self) -> None:
        sample_xml = """<?xml version="1.0" encoding="UTF-8"?>
        <work><text><body><div0 n="*A">
          <entry key="lo/gos"><form><orth lang="greek">lo/gos</orth></form>
            <sense n="1">word, <tr >speech</tr>, cf. <foreign lang="greek">le/gw</foreign>.</sense>
          </entry>
          <entry key="a)/atos2"><form><orth lang="greek">a)/atos</orth></form><sense n="1">insatiate</sense></entry>
          <entry key="a)/atos1"><form><orth lang="greek">a)/atos</orth></form><sense n="1">inviolable</sense></entry>
        </div0></body></text></work>
        """
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            src = tdp / "ml.xml"
            gz = tdp / "ml.db.gz"
            src.write_text(sample_xml, encoding="utf-8")
            _, n_entries, n_prefix, _ = build_dictionary_db(
                src, gz, is_greek=True, title="Test ML", author="LS"
            )
            self.assertEqual(3, n_entries)
            self.assertEqual(2, n_prefix)

            db = tdp / "out.db"
            db.write_bytes(gzip.decompress(gz.read_bytes()))
            conn = sqlite3.connect(db)
            try:
                rows = conn.execute(
                    "SELECT sort_order, entry_key, headword, headword_normalized, prefix3, body_html "
                    "FROM entries ORDER BY sort_order"
                ).fetchall()
                self.assertEqual(["a)/atos1", "a)/atos2", "lo/gos"], [r[1] for r in rows])
                self.assertEqual("λόγος", rows[2][2])
                self.assertEqual("λογοσ", rows[2][3])
                self.assertIn("λέγω", rows[2][5])
                toc = conn.execute("SELECT letter, prefix3, first_sort_order, entry_count FROM toc_prefix ORDER BY first_sort_order").fetchall()
                self.assertEqual([("Α", "αατ", 0, 2), ("Λ", "λογ", 2, 1)], toc)
            finally:
                conn.close()

    def test_dictionary_ml_upstream_fixes_and_nested_lang(self) -> None:
        sample_xml = """<?xml version="1.0" encoding="UTF-8"?>
        <work><text><body>
          <entry key="mnhsth/r"><form><orth lang="greek">mnhsth/r</orth></form>
            <note anchored="yes" type="alt" lang="greek">mnhsth/r, <foreign lang="en">doric</foreign> <foreign lang="greek">mnasthfailing on lembuf []</foreign></note>
            <note anchored="yes" type="alt" lang="greek">/r, h=ros, o(,</note>
            <note anchored="yes" type="alt" lang="greek">#skipped mna/omai</note>
            <sense n="1">wooer, <foreign lang="greek">z#</foreign> and <foreign lang="greek">[\\h\\ \\v\\ \\h\\]</foreign></sense>
          </entry>
          <entry key="mukth/r"><form><orth lang="greek">mukth/r</orth></form>
            <note anchored="yes" type="alt" lang="greek">mukthfailing on lembuf []</note>
            <note anchored="yes" type="alt" lang="greek">/r, h=ros, o(,</note>
            <sense n="1">nose</sense>
          </entry>
          <entry key="swth/r"><form><orth lang="greek">swth/r</orth></form>
            <note anchored="yes" type="alt" lang="greek">swthfailing on lembuf []</note>
            <sense n="1">saviour</sense>
          </entry>
        </body></text></work>
        """
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            src = tdp / "ml.xml"
            gz = tdp / "ml.db.gz"
            src.write_text(sample_xml, encoding="utf-8")
            build_dictionary_db(src, gz, is_greek=True, title="ML", author="LS")
            db = tdp / "out.db"
            db.write_bytes(gzip.decompress(gz.read_bytes()))
            conn = sqlite3.connect(db)
            try:
                by_key = dict(conn.execute("SELECT entry_key, body_html FROM entries").fetchall())
                self.assertIn("<i>doric</i>", by_key["mnhsth/r"])
                self.assertIn("μναστήρ", by_key["mnhsth/r"])
                self.assertNotIn("lembuf", by_key["mnhsth/r"])
                self.assertNotIn("skipped", by_key["mnhsth/r"])
                self.assertIn("ζ\u02b9", by_key["mnhsth/r"])
                self.assertIn("[\u2014 \u23d1 \u2014]", by_key["mnhsth/r"])
                self.assertIn("μυκτήρ", by_key["mukth/r"])
                self.assertNotIn("lembuf", by_key["swth/r"])
            finally:
                conn.close()

    def test_grammar_tables_and_cross_chapter_refs(self) -> None:
        sample_xml = """<?xml version="1.0" encoding="UTF-8"?>
        <TEI.2><text><body>
          <div1 type="Part" n="1"><head>Part I</head>
            <p>Introductory note for Part I.</p>
            <div2 type="Chapter"><head>Sounds</head>
              <div3 id="s1" type="smythp" n="1"><p>See <ref target="s2">2</ref>, <ref target="s822">822</ref>, and <foreign lang="greek">*(/h</foreign>.</p></div3>
            </div2>
            <div2 type="Chapter"><head>Forms</head>
              <div3 id="s2" type="smythp" n="2">
                <p>Intro <table><row role="label"><cell cols="2">Case</cell></row><row><cell>Nom.</cell><cell>rosa</cell></row></table> after.</p>
              </div3>
            </div2>
            <div2 id="s822" type="smythp" n="822">
              <p>Direct smythp div2 without head.</p>
            </div2>
          </div1>
        </body></text></TEI.2>
        """
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            src = tdp / "g.xml"
            out = tdp / "g.epub"
            src.write_text(sample_xml, encoding="utf-8")
            _, n_ch, n_sec = convert_grammar(src, EpubMetadata("urn:test:g", "G", "Auth", "en"), out)
            self.assertEqual(3, n_ch)
            self.assertEqual(3, n_sec)
            self.assertEqual([], validate_epub(out))
            with zipfile.ZipFile(out) as zf:
                ch1 = zf.read("OEBPS/text/ch001.xhtml").decode("utf-8")
                ch3 = zf.read("OEBPS/text/ch003.xhtml").decode("utf-8")
                self.assertIn("Introductory note for Part I.", ch1)
                self.assertIn('href="ch003.xhtml#s822"', ch1)
                self.assertIn('id="s822"', ch3)
                self.assertIn("§822", ch3)
                secs = json.loads(zf.read("OEBPS/sections.json"))
                self.assertEqual("text/ch003.xhtml#s822", secs["822"])
                # Parent Part I and child Sounds share text/ch001.xhtml, so both must share playOrder="1".
                ncx = zf.read("OEBPS/toc.ncx").decode("utf-8")
                self.assertEqual(2, ncx.count('playOrder="1"'))

    def test_grammar_milestone_subsection_prefixing(self) -> None:
        sample_xml = """<?xml version="1.0" encoding="UTF-8"?>
        <TEI.2><text><body>
          <div1 type="Part" n="1"><head>Part I</head>
            <div2 type="section"><head>Alphabet</head>
              <milestone unit="smythp" n="1"/><p>First.</p>
              <milestone unit="smythsub" n="a"/><p>Sub 1a.</p>
              <milestone unit="smythsub" n="b"/><p>Sub 1b.</p>
            </div2>
            <div2 type="section"><head>Vowels</head>
              <milestone unit="smythp" n="2"/><p>Second.</p>
              <milestone unit="smythsub" n="a"/><p>Sub 2a.</p>
            </div2>
          </div1>
        </body></text></TEI.2>
        """
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            src = tdp / "ag.xml"
            out = tdp / "ag.epub"
            src.write_text(sample_xml, encoding="utf-8")
            _, n_ch, n_sec = convert_grammar(src, EpubMetadata("urn:test:ag", "AG", "Auth", "en"), out)
            self.assertEqual(2, n_ch)
            self.assertEqual(5, n_sec)
            self.assertEqual([], validate_epub(out))
            with zipfile.ZipFile(out) as zf:
                secs = json.loads(zf.read("OEBPS/sections.json"))
                self.assertEqual({"1", "1a", "1b", "2", "2a"}, set(secs.keys()))

    def test_book_prose_milestone_split_and_poem(self) -> None:
        prose_xml = """<?xml version="1.0" encoding="UTF-8"?>
        <work><text><body>
          <div1 type="Book" n="1"><p><milestone unit="chapter" n="1"/><milestone unit="section" n="1"/>First.<milestone unit="para"/>Second.</p></div1>
        </body></text></work>
        """
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            src = tdp / "p.xml"
            out = tdp / "p.epub"
            src.write_text(prose_xml, encoding="utf-8")
            spec = WorkSpec(
                id="T", app="latin", source_lang="la", title="T", author="A",
                english_title="T", english_author="A", editor="", translator="",
                work_type="prose", source_xml=src, english_xml=src, cover=tdp / "missing.webp", bundled=True,
            )
            convert_work_xml(src, spec, is_translation=False, output_path=out)
            self.assertEqual([], validate_epub(out))

    def test_write_catalogs_emits_flat_urls_for_remote_works_only(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tdp = pathlib.Path(td)
            lat_books = tdp / "latin" / "books"
            gk_books = tdp / "greek" / "books"
            lat_books.mkdir(parents=True)
            gk_books.mkdir(parents=True)
            b_src = lat_books / "CaesarBG_la.epub"
            b_eng = lat_books / "CaesarBG_en.epub"
            r_src = lat_books / "Horace_la.epub"
            r_eng = lat_books / "Horace_en.epub"
            for f in (b_src, b_eng, r_src, r_eng):
                f.write_bytes(b"epub-bytes")

            base = "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1"
            bundled_spec = WorkSpec(
                id="CaesarBG", app="latin", source_lang="la", title="BG", author="C",
                english_title="GW", english_author="C", editor="", translator="",
                work_type="prose", source_xml=b_src, english_xml=b_eng, cover=tdp / "c.webp", bundled=True,
            )
            remote_spec = WorkSpec(
                id="Horace", app="latin", source_lang="la", title="Carmina", author="H",
                english_title="Odes", english_author="H", editor="", translator="",
                work_type="poem", source_xml=r_src, english_xml=r_eng, cover=tdp / "h.webp", bundled=False,
            )
            write_catalogs([(bundled_spec, b_src, b_eng), (remote_spec, r_src, r_eng)], {}, {}, base_url=base, dist_dir=tdp)

            cat = json.loads((tdp / "latin" / "catalog.json").read_text(encoding="utf-8"))
            self.assertEqual(base, cat["baseUrl"])
            self.assertTrue(cat["flatAssets"])
            by_id = {w["id"]: w for w in cat["works"]}
            self.assertNotIn("url", by_id["CaesarBG"]["original"])
            self.assertEqual(f"{base}/Horace_la.epub", by_id["Horace"]["original"]["url"])
            self.assertEqual(f"{base}/Horace_en.epub", by_id["Horace"]["translation"]["url"])


if __name__ == "__main__":
    unittest.main()
