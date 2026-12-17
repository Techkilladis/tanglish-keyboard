# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Tanglish & English bilingual mobile typists on Android phones who want fast, private, offline-first typing without constantly switching keyboards or modes.

## Product Purpose

Deliver a responsive, privacy-preserving Android keyboard for seamless code-mixed English and **Tanglish** typing, **Slide Typing**, and adaptive **Lexicon** learning.

## Positioning

- **Unified code-mixed typing**: Type English, **Tanglish**, and custom acronyms seamlessly with **Slide Typing** and **Word-Pair Context** ranking without switching keyboards.
- **Offline-first privacy**: All **Lexicon** learning, **Word-Pair Context**, and typing data stay strictly on-device with zero telemetry or cloud keylogging.

## Operating Context

- Primary surface is the Android IME keyboard (action bar, suggestion strip, keycaps, clipboard/emoji/font-typer panels) paired with a native Jetpack Compose Settings companion app.
- Phone-first, compact-width mobile usage (one-handed thumb reach, frequent app switching, portrait/landscape phone orientations).
- Uses domain terminology defined in `GLOSSARY.md` (`Script Mode`, `Romanized Mode`, `Transliteration Mode`, `Tanglish`, `Lexicon`, `Slide Typing`, `Learned Word`, `Word-Pair Context`, `Candidate`, `Literal Fallback`).

## Capabilities and Constraints

- **Target hardware**: Android phones only (compact width; tablet two-pane layouts are out of scope).
- **Technical stack**: Native Android (Jetpack Compose + Material 3 for settings/panels, plus legacy AppCompat/Java IME components).
- **Architecture**: Fork of FUTO Keyboard / LatinIME (`org.futo.inputmethod.latin`).
- **Offline-only**: No cloud sync or remote analytics.

## Brand Commitments

- **Product name**: Tanglish Keyboard (`Techkilladis/tanglish-keyboard`).
- **Domain glossary**: Preserve `GLOSSARY.md` terminology across UI copy and documentation.

## Evidence on Hand

- `GLOSSARY.md`: Canonical Tanglish Keyboard domain terminology.
- `README.md`: Build instructions, FUTO Keyboard heritage, and licensing (`LICENSE.md`).
- `.impeccable/audit/2026-12-17T18-05-55Z__project.md`: Baseline native Android audit.

## Product Principles

1. **Zero-friction code-mixing**: Bilingual Tanglish + English typing should feel effortless, without mode-switching tax.
2. **Strict on-device privacy**: Never transmit keystrokes, learned words, or personal dictionary data off-device.
3. **One-handed phone ergonomics**: Primary controls, touch targets, and navigation must work comfortably on a phone screen.
4. **Honest native craft**: Follow Material 3 and Android system conventions (edge-to-edge, TalkBack, font scaling, dark/light themes).

## Accessibility & Inclusion

- Material 3 minimum 48×48 dp touch targets across all interactive controls.
- Full TalkBack support (meaningful `contentDescription` and `onClickLabel` strings, proper semantic roles).
- Clean scaling at large system font sizes (`fontScale >= 1.3`) without clipping.
- Respect Android system Reduce Motion / Remove Animations (`ANIMATOR_DURATION_SCALE`).
