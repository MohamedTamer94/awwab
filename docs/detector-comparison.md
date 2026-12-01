# Person detector comparison: EfficientDet-Lite0 vs Ultralytics YOLO

Date: 2026-11-18. Question: should Awwab replace EfficientDet-Lite0 (`models/person_detector.tflite`, used by
`detectPeople` in `ImageFilter.kt`) with YOLO26n, YOLO11n or their `-seg` versions?
Nothing in the app was changed. The frames are copyrighted TV stills and were only evaluated locally;
none is committed or uploaded.

## Recommendation

**Keep EfficientDet-Lite0 for now. If the detector is changed, switch to YOLO26n int8, not to `-seg` yet.**

- YOLO26n int8 is as fast as today's detector (about 10 ms vs 12 ms on this PC, 2 threads), about the same size
  (2.8 MB vs 4.6 MB), and finds somewhat more people: 253 boxes vs 231 on 280 frames at the same 0.35
  threshold, and 3 to 6 fewer "no person found" frames out of 48 hand-checked person frames (13 or 10 vs 16, at threshold 0.35 or 0.25).
- The gain is real but modest, and it was measured only on one kind of footage (see "What this does not show").
  The detector is not the main source of false positives, and a swap needs a proper on-phone test first.
- `-seg` gives masks that follow a person's outline well, and decoding them is almost free (about 0.4 ms).
  But the model itself costs 40 to 60% more than the box-only one, and **my int8 export of the seg models loses
  recall** (yolo26n-seg int8 found 155 boxes where fp32 finds 253). The fp16 seg models are fine but 2 to 3 times
  slower. Not ready; revisit with a person-only head and better quantization (see "Next steps").
- YOLO11n is not worth it: its int8 export loses recall (193 boxes vs 232 fp32) and it is no faster than YOLO26n.

## Not done (and why)

- **The two vdebug sessions were not evaluated.** They are written by the app to its private folder on the phone
  (`files/vdebug`), not on this PC. Pulling them needs adb on the user's phone; I asked and had no answer, so I did
  not touch the phone. The pipeline (`scripts/` in the work folder, below) runs on any folder of `*_frame.jpg`.
- **No timing on the phone.** All times below are from this PC (Intel i7-1255U, LiteRT 2.x interpreter, XNNPACK,
  2 threads). x86 and ARM rank int8 and fp16 models differently, so treat them as relative, not as phone numbers.
  A phone test through the debug build is the next step if a swap is considered.

## Setup

- Frames: 280 saved video frames (`cmp/video`, 320 px wide). Each is squashed to 320x320 exactly as the app does,
  and the same pixels go to every model.
- Today's detector: `person_detector.tflite`, run as the app does (person score >= 0.35, box area >= 1.5% of the frame).
  YOLO models use the same area rule and are compared at confidence 0.25, 0.35 and 0.5. NMS at IoU 0.5 for the TFLite exports.
- Models: Ultralytics 8.4.215 weights `yolo26n`, `yolo11n`, `yolo26n-seg`, `yolo11n-seg` (80-class COCO heads, only "person" used).
- Export: Ultralytics' own TFLite export needs an installer that broke the environment, so I exported ONNX (opset 13),
  replaced `Split` ops with `Slice` (otherwise the TFLite needs the Flex/TensorFlow ops, unusable on Android), scaled
  boxes to 0..1 (without that, int8 destroys the confidence scores), then converted with `onnx2tf`. Calibration for int8
  used 40 of the same frames, so int8 accuracy here is if anything slightly optimistic.
- Hand check: 48 frames (36 where EfficientDet, YOLO26n and YOLO11n disagreed, drawn at random from the 124 that
  disagree, plus 12 where all agree), each reviewed by eye with the boxes drawn. All 48 contain a person, so a frame with
  no box is a missed person. Boxes are 1 per visible person including partly visible ones.

## People found and missed

All 280 frames, boxes kept at the deployed rules. "Empty" = frames with no box. "Empty in 48" = the person-containing sample.

| Detector (fp32/PyTorch unless noted) | conf | boxes | empty / 280 | empty in 48 |
|---|---|---|---|---|
| EfficientDet-Lite0 int8 (today) | 0.35 | 231 | 83 | 16 |
| EfficientDet-Lite0, lower threshold | 0.25 / 0.20 | 268 / 315 | 76 / 67 | 15 / 14 |
| YOLO26n | 0.35 | 253 | 75 | 13 |
| YOLO26n | 0.25 | 283 | 62 | 10 |
| YOLO11n | 0.35 | 232 | 91 | 13 |
| YOLO11n | 0.25 | 262 | 69 | 13 |
| YOLO26n-seg | 0.35 / 0.25 | 253 / 283 | 71 / 55 | 9 / 7 |
| YOLO11n-seg | 0.35 / 0.25 | 264 / 289 | 66 / 55 | 9 / 7 |

- Lowering EfficientDet's threshold does **not** close the gap: at 0.20 it still leaves 14 of the 48 person frames empty,
  against 7 for the seg models at 0.25 (and every extra EfficientDet box is a likelier false one).
- Typical YOLO wins in the sample: a second person at the frame edge (hair, shoulder), people seen only as a blurred
  head, a masked face, a back of a head, a forearm or torso with no face. EfficientDet won on a few: mostly tight
  face close-ups (#14, #17, #20, #29, #46, #47 in my sample), where YOLO26n gave no box at all.
- **Both families miss the same thing**: 22 of 280 frames get no box from any of the five detectors; about 12 of those
  are clear face-only extreme close-ups (a face filling the frame, no body), about 7 are motion blur, 3 have no person.
  A person who is only a face is a gap for body detectors whichever one is used.
- False detections in the sample: no clear false person for either. YOLO gave 2 to 3 doubtful boxes (a thin sliver at
  the frame edge, a tiny box on a hand). EfficientDet had one doubtful tiny dark box.
- Small, distant, side-on people: **not testable here.** Only 5 YOLO26n boxes and 0 EfficientDet boxes are
  smaller than 6% of the frame, because these frames are nearly all close-ups. The claimed safety gain for small
  people remains unmeasured and needs the vdebug frames or wide-shot footage.

## Box quality (for the gender model's crops)

On 147 people found by all of EfficientDet, YOLO26n and YOLO11n (seg conf >= 0.5), compared with the extent of
the segmentation mask:

| | box area / person extent (median) | IoU with person extent (median) |
|---|---|---|
| EfficientDet-Lite0 | 0.96 | 0.85 |
| YOLO26n | 0.90 | 0.88 |
| YOLO11n | 0.92 | 0.89 |

YOLO boxes are a few percent tighter, a small difference. Caveat: the mask extent comes from a YOLO-seg model and is
clipped to its own box, so this slightly favours YOLO; read it as "comparable", not as "YOLO is tighter". Only about
56% of a box is person pixels (median mask fill), so a mask would cover noticeably less background than a box.
Whether tighter boxes help the gender model was not tested; that is the v3 session's measurement.

## Speed and size (this PC, 2 threads, median of 5 passes over 40 frames, machine otherwise quiet)

| Model | file size | ms / frame |
|---|---|---|
| EfficientDet-Lite0 int8 (today) | 4.56 MB | 12.5 |
| YOLO26n int8 | 2.76 MB | 10.6 (9.7 with float input) |
| YOLO26n fp16 | 4.94 MB | 20.2 |
| YOLO11n int8 | 2.94 MB | 10.9 |
| YOLO11n fp16 | 5.35 MB | 27.1 |
| YOLO26n-seg int8 | 3.11 MB | 16.2 (+0.4 mask decode) |
| YOLO26n-seg fp16 | 5.59 MB | 35.6 |
| YOLO11n-seg int8 | 3.22 MB | 13.7 (+0.4 mask decode) |
| YOLO11n-seg fp16 | 5.86 MB | 44.8 |

- int8 is the right export; fp16 is 2 to 3 times slower here and bigger.
- Accuracy after int8 (boxes at 0.35, 280 frames): YOLO26n 259 (fp32 253, fine); YOLO11n 193 (fp32 232, loses recall);
  YOLO26n-seg 155 (fp32 253, loses a lot); YOLO11n-seg 221 (fp32 264, loses some). fp16 matches fp32 for all four.
- The app runs all its models in ~108 ms per frame on the Snapdragon 7 Gen 3, so the detector is a small part of it either way;
  a swap to YOLO26n int8 should be roughly neutral, and `-seg` adds a few ms. This is unverified on the phone.
- The YOLO heads still output 80 classes; a person-only head would shrink the model and output further and likely speed it up.

## Segmentation masks

Overlays on 12 frames (YOLO26n-seg and YOLO11n-seg fp16, plus YOLO26n-seg int8):

- fp16 masks follow shoulders, hair and the edge of the head well, including partly hidden people and a person
  lying down. They would give covers that follow the outline instead of a rectangle. YOLO11n-seg masks are slightly
  more ragged in one frame.
- Masks cover the full visible person including hair, which is the right thing for hiding someone.
- Letterbox bars in the captured frame (the white strip at the left of some frames) get partly masked as person; harmless
  but worth cropping before inference.
- The int8 YOLO26n-seg masks are unusable as exported (people missed outright). YOLO11n-seg int8 was not inspected visually.
- Cost: mask decode (coefficients times 80x80 prototype, resize, threshold; 6 people at most) took about 0.4 ms in
  numpy on this PC. On the phone it would be native code, but it also needs the upsample and a path or bitmap drawn into the
  overlay; I did not build that. The real extra cost is the heavier model: +3 to 6 ms int8, +15 ms fp16 on this PC.

## Licensing

- Ultralytics code and weights: AGPL-3.0 (package metadata and its LICENSE). Awwab is GPL-3.0; GPL-3.0 section 13 lets
  the two be combined, provided the complete source of the combined work is published under those terms. Awwab publishes
  all its source, so this holds. The app's source and the converted `.tflite` build recipe (export script) should be in the repo.
- Training data: the Ultralytics detection and segmentation weights are trained on COCO, which EfficientDet-Lite0 was too
  (`MODELS.md` already lists it as COCO), so the data question is no different from today. As I know it, COCO annotations are
  CC BY 4.0 and its images are Flickr images under various licences, used for training without redistribution of the images;
  I could not re-read the terms page from here, so confirm at https://cocodataset.org/#termsofuse before release.
- Attribution to add if switched: "Object detection: Ultralytics YOLO (AGPL-3.0), https://github.com/ultralytics/ultralytics;
  weights trained on COCO (CC BY 4.0 annotations, Lin et al. 2014)", plus the source link for the export recipe, in `MODELS.md`
  and the About screen. Note this replaces EfficientDet's Apache-2.0 line.
- Practical risk: Ultralytics also sells an enterprise licence and is active in enforcing AGPL on closed-source users; Awwab
  is open source so it is on the right side, but a later move to a closed or dual-licensed build would block this model.

## What this does not show

- Evaluated on 280 frames from one TV source, nearly all close-ups. No distant or small people, no real
  vdebug frames, no phone timing, no check against the gender model.
- The hand-check is a sample of 48 frames (chosen mostly among disagreements, which exaggerates the difference
  between detectors). The whole-set counts (231 vs 253 boxes) are unbiased; the per-sample miss counts are not a rate.
- There is no ground truth for the other 232 frames, so "boxes" and "empty" are counts, not precision and recall.

## Next steps, if a swap is considered

1. Pull the two vdebug sessions with adb (ask first; no notification shade) and rerun `scripts/` on them. This is where small and
   distant people show up.
2. Time `yolo26n_nb_integer_quant.tflite` through the debug build on the phone against `person_detector.tflite`.
3. For `-seg`: re-export with a person-only head and calibrate on a mix of frames, then recheck recall. Only then decide whether
   outline covers are worth the extra milliseconds.

## Reproduce

Work folder on this PC: `/mnt/data/video-downloads/_output_/awwab-work/detbench/` (venv, weights, ONNX and TFLite exports,
`scripts/`: `run_edl.py`, `run_yolo.py`, `split2slice.py`, `normbox.py`, `run_tflite.py`, `run_seg.py`, `cmp.py`, `table.py`, `boxq.py`,
`timeall.py`). It also holds the review sheets of copyrighted frames (`sheets/`) and must not be committed or shared. The scripts are not
in the repo; say if you want them added under `tools/`.
