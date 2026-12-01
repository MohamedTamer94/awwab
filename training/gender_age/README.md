# Person gender/age classifier

A small model that labels a cropped person or face as man, woman, boy, girl or "other" (not a person).
Version 3 learns from SigLIP 2 (distillation); see `docs/gender-v3-plan.md`. the v3 report is `report.json` (all three students), v2's is `report_v2.json`.
The Awwab browser uses it to blur people of the gender each user chooses. Children pass only when
the model is very sure; otherwise a person is treated as an adult.

- `make_notebook.py` builds `train_gender_age.ipynb` (edit the Python, then re-run it).
- Run the notebook on Kaggle (GPU T4 ×2, Internet on, Run All). It downloads the data, has the teacher label
  it, trains up to three students (6–8 h), prints a test report and saves `awwab_gender_age.zip`.

## Data and attribution

- FairFace (Kärkkäinen & Joo, WACV 2021), CC BY 4.0 — faces with gender and age. Ages 0–9 are
  children; 10–19 are treated as adults.
- Open Images V7 (Google), annotations CC BY 4.0, images CC BY 2.0 — Man/Woman/Boy/Girl/Person bodies,
  human faces, and animals/statues/dolls for "other".
- Teacher: SigLIP 2 (Google, Apache-2.0), used only to label the training crops; it is not shipped.
- Starting weights: torchvision MobileNetV3 (BSD-3-Clause), timm `tf_efficientnet_lite0` (Apache-2.0).

No explicit images are used.
