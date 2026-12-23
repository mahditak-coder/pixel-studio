# Persian neural voice samples

These five WAV files are made by the offline voice path of the app:
`PersianG2p` phonemes passed as phoneme codepoints to sherpa-onnx 2.0.4
`OfflineTts` (VITS/Piper) with the model `vits-piper-fa_IR-amir-medium`
(CC0, 22,050 Hz, 157 tokens). Each file is mono, 16-bit PCM, 22,050 Hz.

Regenerate with:

```
python3 tools/generate_voice_samples.py --model-dir <dir with fa_IR-amir-medium.onnx and tokens.txt>
```

| File | Exact text | Duration | Peak amplitude | Size (bytes) |
| --- | --- | --- | --- | --- |
| `water.wav` | `آب مایه حیات است و همه موجودات به آن نیاز دارند.` | 3.270340 s (72,111 samples) | 0.564539 (18,498 / 32767) | 144,266 |
| `moon.wav` | `ماه دور زمین می‌گردد و در آسمان شب دیده می‌شود.` | 2.712472 s (59,810 samples) | 0.648105 (21,236 / 32767) | 119,664 |
| `plants.wav` | `گیاهان از آب و نور خورشید غذا می‌سازند.` | 3.041814 s (67,072 samples) | 0.577704 (18,930 / 32767) | 134,188 |
| `sound.wav` | `صدا با لرزش هوا به گوش ما می‌رسد.` | 2.101406 s (46,336 samples) | 0.622766 (20,406 / 32767) | 92,716 |
| `heart.wav` | `قلب خون را در بدن می‌گرداند و اکسیژن را به همه جا می‌رساند.` | 3.006893 s (66,302 samples) | 0.743906 (24,376 / 32767) | 132,648 |

Total size: 623,482 bytes (about 0.6 MB).

Checks: all five files have 0 clipped samples (no sample reaches ±32767), all
peaks are above 0.5, so no file is silence, and all durations are between 2 and
5 seconds.

## Phoneme output of `PersianG2p` (what the model received)

- `water.wav`: `ˈɑb mɑjˈe hijˈɑt ˈast ˈo hamˈe mudʒudˈɑt bˈe ˈɑn nijˈɑz dɑrˈand`
- `moon.wav`: `mˈɑh dˈur zamˈin mˈiɡarˈadd ˈo dˈar ɑsamˈɑn ʃb didˈe miʃˈavad`
- `plants.wav`: `ɡijɑhˈɑn ˈaz ˈɑb ˈo nˈur xuraʃˈid q1azˈɑ mˈisɑzˈand`
- `sound.wav`: `sadˈɑ bˈɑ larˈazʃ havˈɑ bˈe ɡˈuʃ mˈɑ mˈirˈasd`
- `heart.wav`: `q1ˈalb xˈun rˈɑ dˈar bˈadn mˈiɡaradˈɑnd ˈo akasˈiʒn rˈɑ bˈe hamˈe dʒˈɑ mˈirasˈɑnd`

Known limits of the current G2P rules (the pronunciation dictionary is a later
step): short vowels in words that are not in `PersianG2p.EXCEPTIONS` are
approximated. For example `شب` is `ʃb`, `بدن` is `bˈadn`, `خورشید` is
`xuraʃˈid`, `اکسیژن` is `akasˈiʒn`, and suffix stress is sometimes doubled
(`mˈiɡarˈadd`, `mˈirˈasd`). All phonemes are valid model tokens.
