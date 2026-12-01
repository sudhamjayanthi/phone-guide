# Phone Guide

Phone Guide helps older adults and anyone who wants to become more confident using an Android phone. Say or type what you want to do in Telugu, Hindi, or English. The guide gives one instruction at a time and can highlight the next control on supported screens.

## Try the app

```sh
docker compose up --build
```

Open [Phone Guide](http://localhost:3000) to view and manually control the actual Android APK in a disposable emulator. No API keys or `.env` file are needed. The first run builds the APK and downloads Android plus a checksum-verified 977 MB model. Default software emulation is experimental and can be very slow; Linux KVM acceleration is recommended. Browser microphone forwarding is not implemented. The host emulator mirror was verified; container boot remains unverified. [Setup and limits](app/web/README.md).

## Approach

- An on-device language model uses the goal and the current screen to suggest the next step. Speech recognition runs separately on the phone.
- A read-only accessibility overlay points to a verified control. The person performs each tap, swipe, or other action, and the guide checks the resulting screen.
- The interface uses large, readable controls and high-contrast text. Voice and text are both available.

## Product rules

- Keep request, screen, and audio data local.
- Show one actionable step at a time. Ask for help or stop when the next step is unclear.
- Verify supported phones, languages, and guidance in live tests before claiming they work.

## Design direction

These are the user's design preferences: industrial, raw, super minimal and modern, with abstract depth and beautiful Gemini-like ambient gradient motion.
Keep the primary interface clean black and white with big, bold, highly legible type; light and dark palettes are both welcome.
Use clean icons and a few large, familiar buttons readable by an 80-year-old, with correct English, Hindi and Telugu glyphs through system font fallback.
Make voice the first option, reduce reading, and feel like an easy helper. Avoid accordions, hidden navigation, dense chat and filler labels.
Show one instruction explaining what to do and why, highlight its target, and let the person make every tap.
Keep ambient voice illustration secondary to usability and an honestly working core. [Voice panel concept](app/design/voice-panel-concept.png).

The Android project, setup, and product handoff live in [app/](app/README.md).
