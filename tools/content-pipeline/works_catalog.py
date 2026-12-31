"""Catalog definitions for all Latin and Greek works, grammars, and dictionaries."""

from __future__ import annotations

import os
import pathlib
from dataclasses import dataclass

PIPELINE_DIR = pathlib.Path(__file__).resolve().parent
REPO_ROOT = PIPELINE_DIR.parent.parent
SOURCES_DIR = PIPELINE_DIR / "sources"
DIST_DIR = PIPELINE_DIR / "dist"
CLASSICS_TOOLS_DIR = pathlib.Path(
    os.environ.get("CLASSICS_FORMATTING_TOOLS_DIR", str(REPO_ROOT.parent / "ClassicsFormattingTools"))
) / "Classics"

LATIN_RAW = REPO_ROOT / "latinreader/src/main/res/raw"
LATIN_DRAWABLE = REPO_ROOT / "latinreader/src/main/res/drawable"
GREEK_RAW = REPO_ROOT / "greekreader/src/main/res/raw"
GREEK_DRAWABLE = REPO_ROOT / "greekreader/src/main/res/drawable"
CORE_DRAWABLE = REPO_ROOT / "core/src/main/res/drawable"


def _external_source(staged_name: str, classics_rel: str) -> pathlib.Path:
    """Prefer staged file in ``sources/``; fall back to sibling ClassicsFormattingTools repo."""
    staged = SOURCES_DIR / staged_name
    if staged.exists():
        return staged
    return CLASSICS_TOOLS_DIR / classics_rel


@dataclass(frozen=True)
class WorkSpec:
    id: str
    app: str  # "latin" or "greek"
    source_lang: str  # "la" or "grc"
    title: str
    author: str
    english_title: str
    english_author: str
    editor: str
    translator: str
    work_type: str  # "prose" or "poem"
    source_xml: pathlib.Path
    english_xml: pathlib.Path
    cover: pathlib.Path
    bundled: bool
    toc_labels: dict[str, str] | None = None
    text_n: str | None = None
    is_beta_code: bool = False
    description: str = ""


LYSIAS_TITLES: dict[str, str] = {
    "1": "On the Murder of Eratosthenes",
    "2": "Funeral Oration",
    "3": "Against Simon: Defense",
    "4": "On a Wound by Premeditation",
    "5": "For Callias",
    "6": "Against Andocides",
    "7": "Defense in the Matter of the Olive Stump",
    "8": "Accusation of Calumny",
    "9": "For the Soldier",
    "10": "Against Theomnestus 1",
    "11": "Against Theomnestus 2",
    "12": "Against Eratosthenes",
    "13": "Against Agoratus",
    "14": "Against Alcibiades 1",
    "15": "Against Alcibiades 2",
    "16": "In Defense of Mantitheus",
    "17": "On the Property of Eraton",
    "18": "On the Property of the Brother of Nicias: Peroration",
    "19": "On the Property of Aristophanes",
    "20": "For Polystratus",
    "21": "Defense Against a Charge of Taking Bribes",
    "22": "Against the Corn-Dealers",
    "23": "Against Pancleon",
    "24": "On the Refusal of a Pension",
    "25": "Defense Against a Charge of Subverting the Democracy",
    "26": "On the Scrutiny of Evandros",
    "27": "Against Epicrates and His Fellow-Envoys",
    "28": "Against Ergocles",
    "29": "Against Philocrates",
    "30": "Against Nicomachus",
    "31": "Against Philon",
    "32": "Against Diogeiton",
    "33": "Olympic Oration",
    "34": "Against the Subversion of the Ancestral Constitution",
}

WORKS: list[WorkSpec] = [
    # --- Latin (9 works; bundled flags reflect current 4 locked + recommended Livy, easily adjusted in Phase 7) ---
    WorkSpec(
        id="CaesarBG",
        app="latin",
        source_lang="la",
        title="De Bello Gallico",
        author="C. Julius Caesar",
        english_title="The Gallic War",
        english_author="Caesar",
        editor="T. Rice Holmes",
        translator="W. A. McDevitte, W. S. Bohn",
        work_type="prose",
        source_xml=LATIN_RAW / "caes_bg_lat.xml",
        english_xml=LATIN_RAW / "caes_bg_eng.xml",
        cover=LATIN_DRAWABLE / "work_de_bello_gallico.webp",
        bundled=True,
    ),
    WorkSpec(
        id="VirgA",
        app="latin",
        source_lang="la",
        title="Aeneid",
        author="P. Vergilius Maro",
        english_title="The Aeneid",
        english_author="Vergil",
        editor="J. B. Greenough",
        translator="Theodore C. Williams",
        work_type="poem",
        source_xml=LATIN_RAW / "verg_a_lat.xml",
        english_xml=LATIN_RAW / "verg_a_eng.xml",
        cover=LATIN_DRAWABLE / "work_aeneid.webp",
        bundled=True,
    ),
    WorkSpec(
        id="OvidM",
        app="latin",
        source_lang="la",
        title="Metamorphoses",
        author="P. Ovidius Naso",
        english_title="Metamorphoses",
        english_author="Ovid",
        editor="Hugo Magnus",
        translator="Brookes More",
        work_type="poem",
        source_xml=LATIN_RAW / "ovid_met_lat.xml",
        english_xml=LATIN_RAW / "ovid_met_eng.xml",
        cover=LATIN_DRAWABLE / "work_metamorphoses.webp",
        bundled=True,
    ),
    WorkSpec(
        id="Lucretius",
        app="latin",
        source_lang="la",
        title="De Rerum Natura",
        author="T. Lucretius Carus",
        english_title="On the Nature of Things",
        english_author="Lucretius",
        editor="William Ellery Leonard",
        translator="William Ellery Leonard",
        work_type="poem",
        source_xml=LATIN_RAW / "lucretius_lat.xml",
        english_xml=LATIN_RAW / "lucretius_eng.xml",
        cover=LATIN_DRAWABLE / "work_de_rerum_natura.webp",
        bundled=True,
    ),
    WorkSpec(
        id="Livy1",
        app="latin",
        source_lang="la",
        title="Ab Urbe Condita, liber I-II",
        author="Titus Livius",
        english_title="The History of Rome, Books 1-2",
        english_author="Livy",
        editor="Benjamin Oliver Foster, Ph.D.",
        translator="Benjamin Oliver Foster, Ph.D.",
        work_type="prose",
        source_xml=LATIN_RAW / "livy_01_02_lat.xml",
        english_xml=LATIN_RAW / "livy_01_02_eng.xml",
        cover=LATIN_DRAWABLE / "work_ab_urbe_condita.webp",
        bundled=True,
        toc_labels={"1": "Book 1", "1s": "Book 1 Periocha", "2": "Book 2", "2s": "Book 2 Periocha"},
    ),
    WorkSpec(
        id="Horace",
        app="latin",
        source_lang="la",
        title="Carmina",
        author="Q. Horatius Flaccus",
        english_title="The Odes and Carmen Saeculare of Horace",
        english_author="Horace",
        editor="Paul Shorey and Gordon J. Laing",
        translator="John Conington",
        work_type="poem",
        source_xml=LATIN_RAW / "hor_carm_lat.xml",
        english_xml=LATIN_RAW / "hor_carm_eng.xml",
        cover=LATIN_DRAWABLE / "work_carmina.webp",
        bundled=False,
    ),
    WorkSpec(
        id="Petronius",
        app="latin",
        source_lang="la",
        title="Satyricon, Fragmenta, and Poems",
        author="G. Petronius Arbiter",
        english_title="Satyricon, Fragmenta, and Poems",
        english_author="Petronius",
        editor="Michael Heseltine",
        translator="Michael Heseltine",
        work_type="prose",
        source_xml=LATIN_RAW / "petr_lat.xml",
        english_xml=LATIN_RAW / "petr_eng.xml",
        cover=LATIN_DRAWABLE / "work_satyricon.webp",
        bundled=False,
    ),
    WorkSpec(
        id="SalJug",
        app="latin",
        source_lang="la",
        title="Bellum Jugurthinum",
        author="C. Sallustius Crispus",
        english_title="The Jugurthine War",
        english_author="Sallust",
        editor="John Selby Watson",
        translator="John Selby Watson",
        work_type="prose",
        source_xml=LATIN_RAW / "sallust_jugur_lat.xml",
        english_xml=LATIN_RAW / "sallust_jugur_eng.xml",
        cover=LATIN_DRAWABLE / "work_de_bellum_jugurthinum.webp",
        bundled=False,
    ),
    WorkSpec(
        id="SenApoc",
        app="latin",
        source_lang="la",
        title="Apocolocyntosis",
        author="L. Annaeus Seneca",
        english_title="Apocolocyntosis",
        english_author="Seneca",
        editor="W. H. D. Rouse, M.A. Litt. D.",
        translator="W. H. D. Rouse",
        work_type="prose",
        source_xml=LATIN_RAW / "sen_apoc_lat.xml",
        english_xml=LATIN_RAW / "sen_apoc_eng.xml",
        cover=LATIN_DRAWABLE / "work_apocolocyntosis.webp",
        bundled=False,
    ),
    WorkSpec(
        id="VergEcl",
        app="latin",
        source_lang="la",
        title="Eclogues",
        author="P. Vergilius Maro",
        english_title="Eclogues",
        english_author="Vergil",
        editor="J. B. Greenough",
        translator="J. B. Greenough",
        work_type="poem",
        source_xml=_external_source("verg_ecl_lat.xml", "Vergil/opensource/verg.ecl_lat.xml"),
        english_xml=_external_source("verg_ecl_eng.xml", "Vergil/opensource/verg.ecl_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_1.webp",
        bundled=False,
        toc_labels={str(i): f"Eclogue {i}" for i in range(1, 11)},
        description=(
            "Vergil's ten pastoral poems (Bucolics) depict shepherds conversing in idealized rural landscapes "
            "while reflecting on poetry, love, politics, and the upheaval of late Republican Rome."
        ),
    ),
    WorkSpec(
        id="CicCatil",
        app="latin",
        source_lang="la",
        title="In Catilinam",
        author="M. Tullius Cicero",
        english_title="Against Catiline",
        english_author="Cicero",
        editor="Albert Clark",
        translator="C. D. Yonge",
        work_type="prose",
        source_xml=_external_source("cic_oct1_lat.xml", "Cicero/opensource/cic.oct1_lat.xml"),
        english_xml=_external_source("cic_yonge2_eng.xml", "Cicero/opensource/cic.yonge2_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_2.webp",
        bundled=False,
        text_n="Catil.",
        toc_labels={"1": "In Catilinam I", "2": "In Catilinam II", "3": "In Catilinam III", "4": "In Catilinam IV"},
        description=(
            "Cicero's four famous consular speeches delivered in 63 BCE exposing and defeating the conspiracy "
            "of Lucius Sergius Catilina against the Roman Republic."
        ),
    ),
    # --- Greek (5 bundled + 2 remote candidates) ---
    WorkSpec(
        id="AristotlePol",
        app="greek",
        source_lang="grc",
        title="Politics",
        author="Aristotle",
        english_title="Politics",
        english_author="Aristotle",
        editor="W. D. Ross",
        translator="H. Rackham",
        work_type="prose",
        source_xml=GREEK_RAW / "gk_aristot_pol_gk.xml",
        english_xml=GREEK_RAW / "aristot_pol_eng.xml",
        cover=GREEK_DRAWABLE / "work_politics.webp",
        bundled=True,
    ),
    WorkSpec(
        id="HomerIliad",
        app="greek",
        source_lang="grc",
        title="Iliad",
        author="Homer",
        english_title="Iliad",
        english_author="Homer",
        editor="Thomas W. Allen",
        translator="A. T. Murray, Ph.D.",
        work_type="poem",
        source_xml=GREEK_RAW / "gk_hom_il_gk.xml",
        english_xml=GREEK_RAW / "hom_il_eng.xml",
        cover=GREEK_DRAWABLE / "work_iliad.webp",
        bundled=True,
    ),
    WorkSpec(
        id="HomerOdyssey",
        app="greek",
        source_lang="grc",
        title="Odyssey",
        author="Homer",
        english_title="Odyssey",
        english_author="Homer",
        editor="A. T. Murray",
        translator="A. T. Murray, Ph.D.",
        work_type="poem",
        source_xml=GREEK_RAW / "gk_hom_od_gk.xml",
        english_xml=GREEK_RAW / "hom_od_eng.xml",
        cover=GREEK_DRAWABLE / "work_odyssey.webp",
        bundled=True,
    ),
    WorkSpec(
        id="XenophonAn",
        app="greek",
        source_lang="grc",
        title="Anabasis",
        author="Xenophon",
        english_title="Anabasis",
        english_author="Xenophon",
        editor="E. C. Marchant",
        translator="Carleton L. Brownson",
        work_type="prose",
        source_xml=GREEK_RAW / "gk_xen_anab_gk.xml",
        english_xml=GREEK_RAW / "xen_anab_eng.xml",
        cover=GREEK_DRAWABLE / "work_anabasis.webp",
        bundled=True,
    ),
    WorkSpec(
        id="Lysias",
        app="greek",
        source_lang="grc",
        title="Speeches",
        author="Lysias",
        english_title="Speeches",
        english_author="Lysias",
        editor="W. R. M. Lamb, M.A.",
        translator="W. R. M. Lamb, M.A.",
        work_type="prose",
        source_xml=GREEK_RAW / "gk_lys_gk.xml",
        english_xml=GREEK_RAW / "lys_eng.xml",
        cover=GREEK_DRAWABLE / "work_speeches.webp",
        bundled=True,
        toc_labels=LYSIAS_TITLES,
    ),
    WorkSpec(
        id="Herodotus",
        app="greek",
        source_lang="grc",
        title="Histories",
        author="Herodotus",
        english_title="The Histories",
        english_author="Herodotus",
        editor="A. D. Godley",
        translator="A. D. Godley",
        work_type="prose",
        source_xml=SOURCES_DIR / "herodotus_grc.xml",
        english_xml=SOURCES_DIR / "herodotus_eng.xml",
        cover=CORE_DRAWABLE / "work_default_1.webp",
        bundled=False,
    ),
    WorkSpec(
        id="PlatoRep",
        app="greek",
        source_lang="grc",
        title="Republic",
        author="Plato",
        english_title="The Republic",
        english_author="Plato",
        editor="John Burnet",
        translator="Paul Shorey",
        work_type="prose",
        source_xml=SOURCES_DIR / "plato_republic_grc.xml",
        english_xml=SOURCES_DIR / "plato_republic_eng.xml",
        cover=CORE_DRAWABLE / "work_default_2.webp",
        bundled=False,
    ),
    WorkSpec(
        id="PlatoTet1",
        app="greek",
        source_lang="grc",
        title="Euthyphro, Apology, Crito, Phaedo",
        author="Plato",
        english_title="Euthyphro, Apology, Crito, Phaedo",
        english_author="Plato",
        editor="Harold North Fowler",
        translator="Harold North Fowler",
        work_type="prose",
        source_xml=_external_source("plat_tet1_gk.xml", "Plato/opensource/plat.tet1_gk.xml"),
        english_xml=_external_source("plat_tet1_eng.xml", "Plato/opensource/plat.tet1_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_3.webp",
        bundled=False,
        is_beta_code=True,
        toc_labels={
            "Euthyph.": "Euthyphro",
            "Apol.": "Apology",
            "Crito": "Crito",
            "Phaedo": "Phaedo",
        },
        description=(
            "Plato's First Tetralogy follows the trial, imprisonment, and final day of Socrates, examining "
            "piety, civic duty, philosophy, and the immortality of the soul."
        ),
    ),
    WorkSpec(
        id="SophAnt",
        app="greek",
        source_lang="grc",
        title="Antigone",
        author="Sophocles",
        english_title="Antigone",
        english_author="Sophocles",
        editor="Sir Richard Jebb",
        translator="Sir Richard Jebb",
        work_type="poem",
        source_xml=_external_source("soph_ant_gk.xml", "Sophocles/opensource/soph.ant_gk.xml"),
        english_xml=_external_source("soph_ant_eng.xml", "Sophocles/opensource/soph.ant_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_1.webp",
        bundled=False,
        is_beta_code=True,
        description=(
            "Sophocles' tragedy dramatizes the clash between Antigone's duty to divine law and family "
            "and King Creon's civic decree forbidding the burial of Polynices."
        ),
    ),
    WorkSpec(
        id="EurBacch",
        app="greek",
        source_lang="grc",
        title="Bacchae",
        author="Euripides",
        english_title="Bacchae",
        english_author="Euripides",
        editor="Gilbert Murray",
        translator="T. A. Buckley",
        work_type="poem",
        source_xml=_external_source("eur_ba_gk.xml", "Euripides/opensource/eur.ba_gk.xml"),
        english_xml=_external_source("eur_ba_eng.xml", "Euripides/opensource/eur.ba_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_2.webp",
        bundled=False,
        is_beta_code=True,
        description=(
            "Euripides' late masterpiece depicts the arrival of the god Dionysus in Thebes and the "
            "tragic confrontation with King Pentheus, who refuses to recognize his divinity."
        ),
    ),
    WorkSpec(
        id="HesWD",
        app="greek",
        source_lang="grc",
        title="Works and Days",
        author="Hesiod",
        english_title="Works and Days",
        english_author="Hesiod",
        editor="Hugh G. Evelyn-White",
        translator="Hugh G. Evelyn-White",
        work_type="poem",
        source_xml=_external_source("hes_wd_gk.xml", "Hesiod/opensource/hes.wd_gk.xml"),
        english_xml=_external_source("hes_wd_eng.xml", "Hesiod/opensource/hes.wd_eng.xml"),
        cover=CORE_DRAWABLE / "work_default_3.webp",
        bundled=False,
        is_beta_code=True,
        toc_labels={"WD": "Works and Days"},
        description=(
            "Hesiod's archaic didactic poem blends myth—including Prometheus, Pandora, and the Five Ages "
            "of Man—with practical counsel on justice, honest labor, and the farming year."
        ),
    ),
]
