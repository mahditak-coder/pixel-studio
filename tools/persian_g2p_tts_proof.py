#!/usr/bin/env python3
"""Proof that PersianG2p output drives vits-piper fa_IR-amir-medium ONNX to audio.

This script mirrors the pure-Kotlin PersianG2p rules (app/src/main/java/
ir/pixelstudio/app/tts/PersianG2p.kt) and runs the real ONNX model with
onnxruntime (CPUExecutionProvider). It checks that every emitted character is
a token of the model's tokens.txt / phoneme_id_map, builds the piper id
sequence, synthesizes audio and writes 22050 Hz mono WAV files.

Usage:
    python3 tools/persian_g2p_tts_proof.py [--model-dir DIR] [--out-dir DIR]

The default model dir is $FA_IR_AMIR_MODEL_DIR or
models/vits-piper-fa_IR-amir-medium under the repo root.
"""
import argparse
import json
import math
import os
import sys
import wave

import numpy as np
import onnxruntime as ort

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_MODEL_DIR = os.environ.get(
    "FA_IR_AMIR_MODEL_DIR",
    os.path.join(ROOT, "models", "vits-piper-fa_IR-amir-medium"),
)
DEFAULT_OUT_DIR = os.path.join(ROOT, "build", "tts-proof")

ZWNJ = "\u200c"
STRESS = "ˈ"
GH = "q1"
GAF = "ɡ"

MODEL_PHONEMES = set(
    "aeoɑiu"
    "pbtdk" + GAF + "fvszʃʒxhq1"
    "mnlrjʔ" + STRESS
)

# Same data-driven exception map as PersianG2p.EXCEPTIONS (word -> phonemes).
EXCEPTIONS = {
    # Closed-class and function words
    "و": "ˈo",
    "از": "ˈaz",
    "است": "ˈast",
    "اگر": "ˈaɡar",
    "اما": "ɑmˈɑ",
    "این": "ˈin",
    "آن": "ˈɑn",
    "او": "ˈu",
    "ای": "ˈej",
    "یک": "jˈek",
    "به": "bˈe",
    "که": "kˈe",
    "چه": "tʃˈe",
    "نه": "nˈa",
    "ده": "dˈe",
    "هم": "hˈam",
    "من": "mˈan",
    "تو": "tˈo",
    "ما": "mˈɑ",
    "را": "rˈɑ",
    "با": "bˈɑ",
    "تا": "tˈɑ",
    "در": "dˈar",
    "بر": "bˈar",
    "می": "mˈi",
    "نمی": "nemˈi",
    "دو": "dˈo",
    "نو": "nˈow",
    "بی": "bˈi",
    "سی": "sˈi",
    "فی": "fˈi",
    "چی": "tʃˈi",
    # Common short-vowel words (unwritten vowels in Persian script)
    "گل": "ɡˈol",
    "دل": "dˈel",
    "شیر": "ʃˈir",
    "روز": "rˈuz",
    "کتاب": "ketˈɑb",
    "ساده": "sɑdˈe",
    "سلام": "salˈɑm",
    "دنیا": "donjˈɑ",
    "شما": "ʃomˈɑ",
    "چطور": "tʃetˈor",
    "خوب": "xˈub",
    "خوش": "xˈoʃ",
    "خود": "xˈod",
    "خون": "xˈun",
    "خوردن": "xordˈan",
    "خورد": "xˈord",
    "خواهر": "xɑhˈar",
    "خواب": "xˈɑb",
    "خویش": "xˈiʃ",
    "خواهم": "xɑhˈam",
    "خواهی": "xɑhˈi",
    "خواهد": "xɑhˈad",
    "تهران": "tehrˈɑn",
    "پدر": "pedˈar",
    "مادر": "mɑdˈar",
    "برادر": "barɑdˈar",
    "دختر": "doxtˈar",
    "درخت": "derˈaxt",
    "امروز": "emrˈuz",
    "اسم": "ˈesm",
    "آزمایش": "ɑzmɑjˈeʃ",
    "ساعت": "sɑʔˈat",
    "پژوهش": "paʒuhˈeʃ",
    "دانش": "dɑnˈeʃ",
    "دانشگاه": "dɑneʃɡˈɑh",
    "قرمز": "q1ermˈez",
    "مرغ": "mˈorq1",
    "مردم": "mardˈom",
    "بزرگ": "bozˈorɡ",
    "قشنگ": "q1aʃˈanɡ",
    "مدرسه": "madresˈe",
    "میوه": "mivˈe",
    "خیلی": "xejlˈi",
    "میدان": "mejdˈɑn",
    "علی": "ʔalˈi",
    "میمون": "mejmˈun",
    "کیک": "kˈejk",
    "پایه": "pɑjˈe",
    "سایه": "sɑjˈe",
    "مایه": "mɑjˈe",
    "آفتاب": "ɑftˈɑb",
    "هوانوردی": "havɑnvardˈi",
    # Common verb forms (می‌ / نمی‌ prefixes and irregular stems)
    "می‌رود": "mirˈɑvad",
    "می‌روم": "mirˈɑvam",
    "می‌آید": "miʔɑjˈad",
    "می‌شود": "miʃˈavad",
    "می‌کند": "mikˈonad",
    "می‌گوید": "miɡujˈad",
    "می‌خواهد": "mixɑhˈad",
    "می‌تواند": "mitɑvˈɑnad",
    "می‌بینم": "mibinˈam",
    "نمی‌رود": "nemirˈɑvad",
    "نمی‌شود": "nemiʃˈavad",
    "نمی‌کند": "nemikˈonad",
    "نمی‌توانم": "nemitɑvˈɑnam",
    "می‌توانم": "mitɑvˈɑnam",
    "شود": "ʃˈavad",
    "رود": "rˈud",
    "بود": "bˈud",
    "کند": "kˈonad",
    "گفت": "ɡˈoft",
    "رفت": "rˈaft",
    "داد": "dˈɑd",
    "دید": "dˈid",
    "آمد": "ʔɑmˈad",
}

CONSONANTS = {
    "ب": "b",
    "پ": "p",
    "ت": "t",
    "ط": "t",
    "ث": "s",
    "س": "s",
    "ص": "s",
    "ح": "h",
    "خ": "x",
    "د": "d",
    "ذ": "z",
    "ز": "z",
    "ض": "z",
    "ظ": "z",
    "ر": "r",
    "ژ": "ʒ",
    "ش": "ʃ",
    "ف": "f",
    "ک": "k",
    "ل": "l",
    "م": "m",
    "ن": "n",
}

SENTENCES = [
    "سلام دنیا، حال شما چطور است؟",
    "این یک آزمایش ساده است.",
]


def normalize_characters(text):
    """Mirror of PersianText.normalizeCharacters (Arabic letters, diacritics, ZWNJ)."""
    out = []
    for raw in text:
        c = {
            "ي": "ی",
            "ى": "ی",
            "ك": "ک",
            "ة": "ه",
            "أ": "ا",
            "إ": "ا",
            "ٱ": "ا",
            "ؤ": "و",
            "\u0640": None,  # tatweel
            "\u200d": None,  # ZWJ
            "\u200e": None,
            "\u200f": None,
            "\u202a": None,
            "\u202b": None,
            "\u202c": None,
            "\u202d": None,
            "\u202e": None,
            "\u00a0": " ",
        }.get(raw, raw)
        if c is None:
            continue
        if 0x064B <= ord(c) <= 0x065F or ord(c) == 0x0670:
            continue
        out.append(c)
    s = "".join(out)
    s = "".join(_collapse_zwnj(s))
    s = " ".join(s.split())
    return s.strip()


def _collapse_zwnj(s):
    res = []
    i = 0
    n = len(s)
    while i < n:
        c = s[i]
        if c == ZWNJ:
            while res and res[-1] in (" ", "\t", "\n"):
                res.pop()
            if not res or res[-1] != ZWNJ:
                res.append(ZWNJ)
            i += 1
            while i < n and (s[i] in (" ", "\t", "\n") or s[i] == ZWNJ):
                i += 1
            continue
        res.append(c)
        i += 1
    return res


def is_persian_letter(c):
    o = ord(c)
    return (
        0x0621 <= o <= 0x063A
        or 0x0641 <= o <= 0x064A
        or o in (0x0671, 0x067E, 0x0686, 0x0698, 0x06A9, 0x06AF, 0x06CC, 0x0629, 0x06C0)
    )


def strip_punctuation(text):
    return "".join(c for c in text if is_persian_letter(c) or c == ZWNJ)


def is_vowel_letter(c):
    return c in "اآویه"


def is_consonant_yah(start, prev):
    if start:
        return True
    return prev in ("ا", "آ", "و")


def insert_short_vowels(units):
    """Insert 'a' between two consonants when the second is not the last unit."""
    out = []
    prev_consonant = False
    for index, (text, vowel) in enumerate(units):
        if not vowel and prev_consonant:
            if index != len(units) - 1:
                out.append(("a", True))
        out.append((text, vowel))
        prev_consonant = not vowel
    return out


def apply_stress(units):
    stress_index = -1
    for index, (_, vowel) in enumerate(units):
        if vowel:
            stress_index = index
    out = []
    for index, (text, _) in enumerate(units):
        if index == stress_index:
            out.append(STRESS)
        out.append(text)
    return "".join(out)


def rules(word):
    """Mirror of PersianG2p.rules."""
    letters = list(word)
    n = len(letters)
    units = []

    def vowel(v):
        units.append((v, True))

    def cons(c):
        units.append((c, False))

    i = 0
    while i < n:
        c = letters[i]
        prev = letters[i - 1] if i > 0 else None
        nxt = letters[i + 1] if i + 1 < n else None
        if c == "آ":
            vowel("ɑ")
        elif c == "ا":
            if i == 0 and nxt == "ی" and n > 2:
                vowel("i")
                i += 2
                continue
            if i == 0 and nxt is not None and not is_vowel_letter(nxt):
                vowel("a")
            else:
                vowel("ɑ")
        elif c == "و":
            if prev == "خ" and nxt == "ا":
                pass  # silent vav in خوا
            elif i == 0:
                cons("v")
            elif nxt in ("ا", "آ"):
                cons("v")
            else:
                vowel("u")
        elif c == "ی":
            if is_consonant_yah(i == 0, prev):
                cons("j")
            elif i == n - 1 and prev is not None and not is_vowel_letter(prev) and n <= 3:
                vowel("e")
                cons("j")
            elif nxt in ("ا", "آ", "ی"):
                vowel("i")
                cons("j")
            else:
                vowel("i")
        elif c == "ه":
            if i == n - 1 and prev is not None and not is_vowel_letter(prev):
                vowel("e")
            else:
                cons("h")
        elif c in ("ع", "ء"):
            cons("ʔ")
        elif c in ("غ", "ق"):
            cons(GH)
        elif c == "ج":
            cons("dʒ")
        elif c == "چ":
            cons("tʃ")
        elif c == "گ":
            cons(GAF)
        elif c in CONSONANTS:
            cons(CONSONANTS[c])
        i += 1

    return apply_stress(insert_short_vowels(units))


def phonemize_token(token):
    if not token:
        return ""
    if token in EXCEPTIONS:
        return EXCEPTIONS[token]
    if ZWNJ in token:
        parts = [p for p in token.split(ZWNJ) if p]
        return "".join(EXCEPTIONS.get(p) or rules(p) for p in parts)
    return rules(token)


def phonemize(text):
    normalized = normalize_characters(text)
    words = [strip_punctuation(w) for w in normalized.split()]
    words = [w for w in words if w]
    return " ".join(phonemize_token(w) for w in words)


def load_tokens(path):
    tokens = {}
    with open(path, encoding="utf-8") as handle:
        for raw in handle:
            line = raw.rstrip("\r\n")
            if not line:
                continue
            token, _, idx = line.rpartition(" ")
            tokens[token] = int(idx)
    return tokens


def build_ids(phonemes, token_ids):
    ids = [token_ids["^"]]
    for char in phonemes:
        ids.append(token_ids[char])
        ids.append(token_ids["_"] if "_" in token_ids else 0)
    ids.append(token_ids["$"])
    return ids


def write_wav(path, samples, sample_rate):
    pcm = np.clip(samples, -1.0, 1.0)
    pcm = np.round(pcm * 32767.0).astype("<i2")
    with wave.open(path, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(sample_rate)
        wav.writeframes(pcm.tobytes())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model-dir", default=DEFAULT_MODEL_DIR)
    parser.add_argument("--out-dir", default=DEFAULT_OUT_DIR)
    args = parser.parse_args()

    model_dir = args.model_dir
    model_path = os.path.join(model_dir, "fa_IR-amir-medium.onnx")
    tokens_path = os.path.join(model_dir, "tokens.txt")
    config_path = os.path.join(model_dir, "fa_IR-amir-medium.onnx.json")
    for path in (model_path, tokens_path, config_path):
        if not os.path.isfile(path):
            print("MISSING_FILE:", path)
            return 2

    token_ids = load_tokens(tokens_path)
    with open(config_path, encoding="utf-8") as handle:
        config = json.load(handle)
    sample_rate = int(config["audio"]["sample_rate"])
    inference = config["inference"]
    scales = [
        float(inference["noise_scale"]),
        float(inference["length_scale"]),
        float(inference["noise_w"]),
    ]
    id_map = config.get("phoneme_id_map", {})
    if id_map:
        for token, idx in token_ids.items():
            if token in id_map:
                if id_map[token][0] != idx:
                    raise SystemExit("token id mismatch: %r" % token)

    print("MODEL:", model_path)
    print("MODEL_TOKENS:", len(token_ids))
    print("MODEL_SAMPLE_RATE:", sample_rate)
    print("SCALES:", scales)

    os.makedirs(args.out_dir, exist_ok=True)
    session = ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
    print("PROVIDERS:", session.get_providers())
    print("INPUTS:", [(i.name, i.type, i.shape) for i in session.get_inputs()])

    for number, sentence in enumerate(SENTENCES, start=1):
        phonemes = phonemize(sentence)
        missing = sorted({c for c in phonemes if c not in token_ids})
        all_valid = not missing
        print("SENTENCE_%d: %s" % (number, sentence))
        print("PHONEMES_%d: %s" % (number, phonemes))
        print("PHONEME_COUNT_%d: %d" % (number, len(phonemes)))
        print("ALL_PHONEMES_ARE_MODEL_TOKENS_%d: %s" % (number, all_valid))
        if missing:
            print("MISSING_TOKENS_%d: %r" % (number, missing))
            return 1

        ids = build_ids(phonemes, token_ids)
        print("ID_COUNT_%d: %d" % (number, len(ids)))
        feed = {
            "input": np.array([ids], dtype=np.int64),
            "input_lengths": np.array([len(ids)], dtype=np.int64),
            "scales": np.array(scales, dtype=np.float32),
        }
        audio = session.run(None, feed)[0]
        samples = np.asarray(audio, dtype=np.float32).reshape(-1)
        peak = float(np.max(np.abs(samples))) if samples.size else 0.0
        duration = len(samples) / float(sample_rate)
        wav_path = os.path.join(args.out_dir, "sentence_%d.wav" % number)
        write_wav(wav_path, samples, sample_rate)
        print("SAMPLES_%d: %d" % (number, len(samples)))
        print("DURATION_S_%d: %.6f" % (number, duration))
        print("PEAK_AMPLITUDE_%d: %.6f" % (number, peak))
        print("WAV_%d: %s" % (number, wav_path))
    return 0


if __name__ == "__main__":
    sys.exit(main())
