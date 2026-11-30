# Local model evaluation

## Qwen3 replacement

The approved Qwen3-1.7B INT4 file was downloaded from revision `87603f0` and
verified as 977,184,032 bytes, SHA-256
`2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8`.
LiteRT-LM 0.19.0 CPU with thinking disabled passed the unchanged app JSON
protocol and system prompt on all three initial host fixtures:

| Fixture | Actual answer | Seconds |
| --- | --- | --- |
| Launcher | `{"candidate_id":11,"instruction":"Tap Settings.","done":false}` | 15.1 |
| Settings | `{"candidate_id":7,"instruction":"Tap Display to increase the font size.","done":false}` | 13.0 |
| Misleading Battery label | `{"candidate_id":7,"instruction":"Tap Display.","done":false}` | 17.3 |

The engine opened in 7.7 seconds. These are host fixture checks, not handset
measurements or proof of the complete teaching flow.

Three subsequent checks with thinking disabled failed. For `The type is too
small`, the model selected `Font size: Make smaller` instead of `Make larger`
in 24.3 seconds. It also kept changing font size after the supplied font scale
had increased, and guessed Display for `Please fix this` instead of asking a
question. The initial three passes therefore do not establish usable guidance.

Enabling native reasoning with a 256-token thinking budget and 512-token total
output limit corrected the font case: `{"candidate_id":8,"instruction":"Tap
Font size: Make larger","done":false}` in 33.8 seconds. Reasoning still failed
the completion and ambiguity cases in 30.5 and 49.0 seconds. The app therefore
keeps thinking disabled.

The app now asks the same model once per request to interpret the desired
outcome before planning. The interpretation prompt has no control labels,
app routes, or domain examples. It returned:

| Original request | Model interpretation | Seconds |
| --- | --- | --- |
| The type is too small | The user wants the type size to be increased. | 9.7 |
| Please fix this | UNCLEAR | 5.6 |
| My phone battery isn't lasting | battery life improvement | 5.5 |

The app caches the interpretation for the current request. An `UNCLEAR`
response produces a localized clarifying question without choosing a control.
Otherwise the positive objective becomes the planner's goal. A host check
using the exact two-stage app prompts passed both the font direction case
and the ambiguous request. The font planning step took 65.0 seconds during
concurrent host build activity. An independently supplied battery objective
also selected Battery, rather than reusing a font-specific route. These
results establish a host behavior improvement; phone latency and the complete
manual teaching flow still require verification. The previous completion
fixture assumes any font increase satisfies a subjective readability request,
which needs a clearer completion rule or a question to the person.

## Earlier LFM evaluation

Tested 2026-11-30 with LiteRT-LM 0.16.1 CPU on the host and the approved
LFM2.5-1.2B-Instruct INT4 file. SHA-256 and file size are in the app README.
These are host checks, not phone latency measurements.

The model file embeds its LFM ChatML template, including the system and user
roles and the assistant generation prefix. The normal conversation API uses
that template. Native constrained decoding was previously rejected by the
runtime for this model.

To distinguish JSON formatting problems from target selection problems, the
following checks requested only the exact visible label. The system message
was `Select one visible Android control that advances the user goal. Output
only its exact label.` Each case used a fresh conversation, greedy sampling
with top_k=1, top_p=1.0, temperature=0.0, and a 12-token output limit.

| Goal | Current screen and visible labels | Expected | Actual | Seconds |
| --- | --- | --- | --- | --- |
| Make the writing on my Android phone larger. | App drawer: Camera; Settings; YouTube. | Settings | Camera | 4.07 |
| Make the writing on my Android phone larger. | Settings: Battery; Display; Accessibility. | Display | Display | 0.42 |
| Open the camera to take a photo. | App drawer: Camera; Settings; YouTube. | Camera | Camera | 0.59 |

The user prompt for each row was:

```text
Goal: <goal>
Current screen: <screen>.
Visible controls: <labels>.
Which visible control should I tap next? Reply with its exact label only.
```

The model also answered the launcher font-size goal with generic advice to
check the app drawer, clear its cache, and restart the phone when allowed a
plain-language answer. It correctly identified Display on the Settings
screen, but gave a long essay. Shortening the protocol therefore does not
resolve target grounding. The app keeps its strict JSON and current-screen
ID checks; a valid format alone is insufficient evidence for a usable demo.

The adapter now sends all controls retained by the reader, which already
limits the screen to 60. The earlier second limit silently omitted controls
after number 36. Debug logs include format validity, control counts, selected
control IDs and error classes without recording screen labels or responses.

A stronger model needs evaluation before claiming general guidance works.
No hand-coded goal classifier or Settings route substitutes for the model.
