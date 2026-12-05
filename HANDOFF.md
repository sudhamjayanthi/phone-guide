# Handoff: continue on a local Mac

Branch: `claude/tender-goodall-mxy7a2`. Everything below is pushed. Written 2026-12-05.

## TL;DR

- The guide logic now works **on a simulated phone** (27/30 once, with Gemma 4 E4B). It has **never run on a real phone or emulator**.
- Cloud sandbox cannot run an Android emulator usefully (no KVM; software mode booted but System UI ANR'd and each `adb` call took ~40 s). **Do the real-device work on your Mac.**
- The original "no available step" bug is still in the Kotlin app. It is not a model problem (see "App bugs").
- Local-on-Note10 is **not viable yet**: E4B is estimated ~70 s/step, E2B ~25 s/step. Cloud is the practical path today.

## Do this next, in order

1. **Reproduce the sim** (5 min, commands below). Confirm you see ~27/30 with E4B.
2. **Capture real screens** from the Note10 (`adb shell uiautomator dump` + `screencap`) for each flow in `cases.py`, and replace the guessed screens in `phone.py` with them. Not written yet: a `capture_real.py` that dumps the tree, converts it to the `{id,label,hint,kind}` control list, and saves a fixture.
3. **Fix the Kotlin app bugs** below, then port the staged pipeline.
4. **Measure on the Note10**: add a debug receiver that logs load time, time to first token and tokens/s for the model. Decide local vs cloud from real numbers.
5. **Cloud path**: add a cloud backend to `run_pipeline.py` (currently local LiteRT only) using JSON-schema structured output, and run the 30 cases against hosted Gemma. Needs a Google AI Studio or OpenRouter key. Free tiers may train on prompts, so use synthetic screens only.
6. **Run `tools/emulator_smoke.py`** on a Pixel emulator once the app builds, for an end-to-end check.

## Run the sim

```bash
git fetch origin && git checkout claude/tender-goodall-mxy7a2
cd app/tools/sim
python3 -m venv .venv && source .venv/bin/activate
pip install litert-lm pillow httpx
curl -L -o gemma-4-E4B-it.litertlm https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm
python run_pipeline.py --dir prompts/p4 --local gemma-4-E4B-it.litertlm --quiet --think-router --out results.json
```

- E2B file: `litert-community/gemma-4-E2B-it-litert-lm` (2.59 GB). E4B is 3.66 GB. `*.litertlm` is gitignored.
- Use `--only font photo` to run a subset. Full run on 4 CPU cores took ~35 min; a Mac GPU/CPU should be faster.
- `render_screens.py` writes `screens.html` first, then needs Python `playwright`; `screens.png` is already committed.

## Files (`app/tools/sim/`)

| File | What it is |
| --- | --- |
| `phone.py` | Simulated One UI phone. Screens, labels and hints are **my guess**, not real. Includes `device_state()`. |
| `cases.py` | 30 cases: text size, photo, selfie, volume, brightness, torch, call, WhatsApp video call, Wi-Fi, scams, unsafe, questions, ambiguous. English, Hindi, Telugu, Tanglish. |
| `run_pipeline.py` | **Current** staged pipeline (router → planner → translate loop). Local LiteRT only. |
| `run_eval.py` | Older single-prompt runner (prompts v1–v3). Has a cloud class (OpenRouter) but is the weaker design. Also holds the label resolver. |
| `prompts/p4/` | Current prompts: `router.txt`, `planner2.txt`, `translate.txt` (`planner.txt`, `verifier.txt`, `planner_done.txt` are dead ends, kept for reference). |
| `real-emulator-home.png` | Real Android 12 emulator screenshot from the cloud run, showing how different a real screen is from the mock. |

## Results so far

| Setup | Score | Note |
| --- | --- | --- |
| Single prompt v1/v2/v3, Gemma 4 E2B | 3/30, 3/30, 5/30 | Random-language output, invented controls, no finish detection |
| Staged pipeline p4, E4B | **27/30** | Fails: `font-smaller`, `photo-selfie`, `wifi-off`. Fixed afterwards, see below |
| Staged pipeline, E4B, after later fixes | stopped at 15/30 | 12 pass; `font-weak-eyes`, `dark-screen`, `ring-low` failed |

- The last router edit (the "must be saved or applied" sentence) is the suspected cause of those three regressions, because those screens have no Apply button. I **reverted it, untested**. Re-run the full suite first.
- E2B is not accurate enough for completion judgment and hidden requirements. Bounded thinking did not help it.

## What worked (keep)

- **Copy the label, not a numeric ID.** Small models copy IDs badly. The harness maps the label to a control.
- **Constrained decoding**: LiteRT-LM `ConstrainedDecodingConfig(provider=LL_GUIDANCE)` + `ResponseFormat.json(schema)`, with `target` as an enum of labels actually on screen. Kills hallucinated controls. Check this exists in the Kotlin API before relying on it (verified in Python only).
- **Router stage** once per request: `type` (do_task/question/unclear/unsafe), `outcome`, `implied_requirements`, `done_when`. How-to questions ("how do I turn off X?") are `do_task`.
- **Evidence in the history**: after each tap, an accessibility-tree diff plus a device-state diff (text size, brightness, volumes, sound mode, Wi-Fi, flashlight, photo count). The model is bad at inferring completion from taps but fine given evidence.
- **Deterministic guards**: loop-breaker (same control and action twice → ban it next step), and "after changing something on a screen with a commit control (Apply/Save/OK/Done), only that control is allowed". Real app must detect commit controls by resource ID or role, not English labels.
- **Translate in a separate call.** Putting the answer language in the planner JSON made it reply in Japanese/Korean/Burmese.

## App bugs found (Kotlin, not yet fixed)

In `app/src/main/java/app/phoneguide/GuideScreenReader.kt`:

1. `if (pkg !in packages) return null`: only the launcher, Settings and Camera are readable, so every other app gives "no available step". This is the original bug.
2. `groupBy { label }.singleOrNull()` silently drops any label that appears twice.
3. Controls are sorted by resource ID, which destroys reading order. Use screen order.
4. Subtitles (`summary`, `subtitle`, …) are deliberately dropped, but they are the strongest hint for which Settings category holds a setting. Keep them, with a privacy filter for message previews.
5. No screenshot is sent, only tree text. A screenshot (`AccessibilityService.takeScreenshot`, Android 11+) plus numbered boxes drawn from the tree would cover canvas/Flutter/WebView screens. Secure screens block it, so fall back to tree-only.
6. Output schema uses a numeric `candidate_id`. Switch to label copying.
7. Add a machine-readable `action` (tap / drag_right / drag_left / swipe) so the overlay can draw direction arrows on sliders.

## Not verified (do not claim these)

- Any behavior on a real phone, emulator or the Note10.
- Real Samsung One UI labels and subtitles. The mock is a guess; the Settings subtitles were written from memory.
- Telugu/Hindi translation quality. Only a script check ran (is the text in the right script). Have a native reader judge.
- Note10 latency. Estimate uses Google's Raspberry Pi 5 CPU numbers as a proxy: E2B ~133 tok/s prefill, 8 tok/s decode; E4B ~51 and 3. At ~1.5k prompt tokens and ~120 output tokens that is ~25 s/step (E2B) and ~70 s/step (E4B). Adreno 640 GPU support in LiteRT-LM is unknown.
- Cloud Gemma, GUI-specific models (GUI-Owl-1.5 2B/4B, Open-AutoGLM) and vision input: none were run.

## Decisions waiting on you

- **Privacy:** cloud breaks the "screen data stays local" rule in the README. Options: opt-in cloud, skip sensitive packages, drop text-field contents, blur before sending, local fallback on newer phones.
- **Safety stance:** teaching wrong is as dangerous as acting wrong for non-technical users. Keep abstaining on low confidence and never guide anything involving OTP, PIN, money, locks or factory reset.
- **Distribution:** Google Play restricts non-accessibility apps that use `AccessibilityService`. Check current policy before building a launch plan around Play.
- **Business:** nothing is validated. Likely payer is an adult child buying for a parent; cloud cost estimate is roughly $0.01 per task (unverified prices). Test with 10 families before pricing.

## Cloud sandbox findings (so you don't repeat them)

- No `/dev/kvm`, no binder, so no Redroid and no fast emulator. `ANDROID_I_WANT_MY_TCG=yes` with `-accel off` boots Android 12 in ~14 min but System UI times out and each `adb` call takes ~40 s.
- Hugging Face, PyPI, OpenRouter and `dl.google.com` are reachable from the sandbox. `litert-lm` 0.20.1 installs from PyPI and runs on CPU.
