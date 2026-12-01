# On-device models (browser filter)

| File | Model | Licence | Source |
|---|---|---|---|
| nsfw.model | GantMan nsfw_model MobileNetV2, converted to TFLite (fp32) | MIT | github.com/GantMan/nsfw_model, via nsfwjs |
| person_detector.tflite | EfficientDet-Lite0 with post-processing (COCO) | Apache-2.0 | download.tensorflow.org task_library |
| gender_age.tflite | Awwab's MobileNetV3-Large, version 3, taught by SigLIP 2 (man / woman / boy / girl / other), fp16, 8.4 MB. Converted from the ONNX with onnx2tf after onnxsim. Chosen over EfficientNet-Lite0 (2x slower than v2 on the phone, Large about 1.5x, similar accuracy on the 19k test set); v2 is in git history | GPL-3.0 (Awwab); teacher SigLIP 2 (Apache-2.0, never shipped); data: FairFace CC BY 4.0, Open Images CC BY 4.0 / CC BY 2.0 | training/gender_age |
| face_detector.tflite | MediaPipe BlazeFace short-range | Apache-2.0 | storage.googleapis.com/mediapipe-models |

Downloaded on first use, not bundled (browser music filter, `app/src/main/java/app/awwab/browser/music`):

| File | Model | Licence | Source |
|---|---|---|---|
| dpdfnet2_48khz_hr.onnx (default), dpdfnet8_48khz_hr.onnx (fast phones), dpdfnet2.onnx (16 kHz, slow phones) | DPDFNet streaming speech enhancement | Apache-2.0 (Ceva, Inc.) | huggingface.co/Ceva-IP/DPDFNet, commit dd6818d, SHA-256 checked |

