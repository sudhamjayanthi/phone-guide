# Phone Guide

Phone Guide helps older adults and anyone who wants to become more confident using an Android phone. Say or type what you want to do in Telugu, Hindi, or English. The guide gives one instruction at a time and can highlight the next control on supported screens.

## Approach

- An on-device language model uses the goal and the current screen to suggest the next step. Speech recognition runs separately on the phone.
- A read-only accessibility overlay points to a verified control. The person performs each tap, swipe, or other action, and the guide checks the resulting screen.
- The interface uses large, readable controls and high-contrast text. Voice and text are both available.

## Product rules

- Keep request, screen, and audio data local.
- Show one actionable step at a time. Ask for help or stop when the next step is unclear.
- Verify supported phones, languages, and guidance in live tests before claiming they work.

The Android project, setup, and product handoff live in [app/](app/README.md).
