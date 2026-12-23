#!/usr/bin/env python3
"""Generate the five educational Persian voice samples in samples/tts/.

The script uses the same pipeline as the Android app: PersianG2p phonemes
(mirrored from app/src/main/java/ir/pixelstudio/app/tts/PersianG2p.kt by
tools/persian_g2p_tts_proof.py) are passed as phoneme codepoints to
sherpa-onnx OfflineTts with the VITS/Piper model fa_IR-amir-medium.
It writes mono 16-bit PCM WAV files at the model sample rate (22050 Hz).

Usage:
    python3 tools/generate_voice_samples.py [--model-dir DIR] [--out-dir DIR]

The default model dir is $FA_IR_AMIR_MODEL_DIR or
models/vits-piper-fa_IR-amir-medium under the repo root.
"""
import argparse
import os
import sys

import numpy as np
import sherpa_onnx

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import persian_g2p_tts_proof as g2p

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_MODEL_DIR = os.environ.get(
    "FA_IR_AMIR_MODEL_DIR",
    os.path.join(ROOT, "models", "vits-piper-fa_IR-amir-medium"),
)
DEFAULT_OUT_DIR = os.path.join(ROOT, "samples", "tts")

# (file name, exact sentence)
SAMPLES = [
    ("water.wav", "آب مایه حیات است و همه موجودات به آن نیاز دارند."),
    ("moon.wav", "ماه دور زمین می‌گردد و در آسمان شب دیده می‌شود."),
    ("plants.wav", "گیاهان از آب و نور خورشید غذا می‌سازند."),
    ("sound.wav", "صدا با لرزش هوا به گوش ما می‌رسد."),
    ("heart.wav", "قلب خون را در بدن می‌گرداند و اکسیژن را به همه جا می‌رساند."),
]


def write_wav(path, samples, sample_rate):
    pcm = np.clip(samples, -1.0, 1.0)
    pcm = np.round(pcm * 32767.0).astype("<i2")
    import wave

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
    for path in (model_path, tokens_path):
        if not os.path.isfile(path):
            print("MISSING_FILE:", path)
            return 2

    token_ids = g2p.load_tokens(tokens_path)
    config = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                model=model_path,
                tokens=tokens_path,
            ),
            num_threads=2,
            debug=False,
        ),
    )
    tts = sherpa_onnx.OfflineTts(config)
    print("SAMPLE_RATE:", tts.sample_rate)
    print("NUM_SPEAKERS:", tts.num_speakers)
    print("LANG:", tts.lang)

    os.makedirs(args.out_dir, exist_ok=True)
    failed = False
    for name, sentence in SAMPLES:
        phonemes = g2p.phonemize(sentence)
        missing = sorted({c for c in phonemes if c not in token_ids})
        if missing:
            print("MISSING_TOKENS:", name, repr(missing))
            failed = True
            continue

        gen_config = sherpa_onnx.GenerationConfig()
        gen_config.sid = 0
        gen_config.speed = 1.0
        gen_config.phoneme_codepoints = [[ord(c) for c in phonemes]]

        audio = tts.generate("", gen_config)
        samples = np.asarray(audio.samples, dtype=np.float32)
        if samples.size == 0:
            print("EMPTY_AUDIO:", name)
            failed = True
            continue

        sample_rate = int(audio.sample_rate)
        duration = samples.size / float(sample_rate)
        peak = float(np.max(np.abs(samples)))
        rms = float(np.sqrt(np.mean(np.square(samples))))
        out_path = os.path.join(args.out_dir, name)
        write_wav(out_path, samples, sample_rate)

        print("FILE:", name)
        print("SENTENCE:", sentence)
        print("PHONEMES:", phonemes)
        print("PHONEME_COUNT:", len(phonemes))
        print("ALL_PHONEMES_ARE_MODEL_TOKENS: True")
        print("SAMPLE_RATE:", sample_rate)
        print("CHANNELS: 1")
        print("BITS_PER_SAMPLE: 16")
        print("SAMPLES:", samples.size)
        print("DURATION_S: %.6f" % duration)
        print("PEAK_AMPLITUDE: %.6f" % peak)
        print("RMS_AMPLITUDE: %.6f" % rms)
        print("BYTES:", os.path.getsize(out_path))
        print("WAV:", out_path)

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
