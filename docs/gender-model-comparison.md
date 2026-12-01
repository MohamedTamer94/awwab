# Gender models compared (2026-11-18)

Can an existing model tell men and women apart much better than Awwab v2? Measured on this PC only; nothing here
goes into the app.

## Test sets

- **Video close-ups:** 280 person crops the app captured from a TV drama (two viewing sessions, debug "save" mode),
  labelled by hand: 99 men, 111 women (children and unclear crops left out). Hard cases: masks and surgical caps,
  side views, low and red light, people seen from behind, long-haired men. Used for evaluation only, never for
  training (copyrighted frames).
- **Photos:** 200 men and 200 women from Awwab's labelled test set (FairFace-style face photos).

## The measure

Women shown by mistake is the worst failure, so models are compared at the same safety level: **the share of men
covered when at most 2% (or 5%) of women would be shown**. Lower is better. A face-only model with no face found
gives no answer, which the app treats as covered.

All models got the same faces, from OpenCV's YuNet detector (Apache-2.0).

## Results

| Model | Licence of the weights | Video: men covered at ≤2% / ≤5% women shown | Photos: same | Accuracy video / photos |
|---|---|---|---|---|
| Awwab v2, body only | ours | 67% / 51% | 34% / 16% | 78% / 88% |
| **Awwab v2, body + face (as in the app)** | ours | **51% / 42%** | **22% / 11%** | 76% / 92% |
| InsightFace `buffalo_l` genderage | non-commercial research only | 66% / 60% (no face for 53) | 64% / 53% | 73% / 80% |
| Human FaceRes (HSE FaceRec) | inherited from VGGFace2 / IMDB-Wiki training data | 49% / 34% (no face for 53) | 68% / 56% | 74% / 79% |
| **SigLIP base (zero-shot, "a photo of a man/woman/boy/girl")** | Apache-2.0 | **20% / 13%** | **10% / 6%** | 91% / 94% |

InsightFace was given its best input preparation (all four colour-order and scaling variants tried; RGB, raw 0–255
was best at 80% on the photos).

## What it means

- **InsightFace and Human are not better than v2**, and both have licences that rule out shipping them. Both are
  face-only, so they can't judge the many people seen from the side, from behind or far away.
- **SigLIP is far better**: on the video close-ups it covers 20% of men where v2 covers 51%, at the same safety for
  women, and its licence allows use. But it is far too big for the phone (an ~93M-parameter image encoder: about
  185 MB at fp16, roughly 300 ms per crop on a phone CPU).
- So the way to a much better on-phone model is **distillation**: SigLIP labels a large set of licence-clean person
  photos (Open Images), and v3 (a small model, a few MB) learns from those labels, plus the hard cases v2 misses.

## Caveats

- The video set is small (210 labelled people) and from one show; the hand labels may contain a few mistakes.
- SigLIP was used zero-shot with simple prompts; better prompts or a small trained head on top may do better still.

## Reproducing

Scripts and data live outside the repo, on `/mnt/data/video-downloads/_output_/awwab-work/cmp/` (models, crops,
labels, `compare.log`, per-crop scores in `rows_*.json`).
