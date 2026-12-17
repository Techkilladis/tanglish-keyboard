# Fork FUTO Keyboard as the base IME

Status: accepted

We are building a personal Android keyboard with adaptive **Slide Typing** for code-mixed English, **Tanglish**, and custom acronyms. We decided to fork `futo-org/android-keyboard` (with its C++ `swipe-library`) rather than **HeliBoard** or **FlorisBoard** because FUTO already provides a modifiable, offline neural swipe decoder using dictionary-constrained beam search, whereas HeliBoard relies on a closed-source Google binary for glide typing and FlorisBoard's swipe and suggestion pipelines are incomplete. This trades OSI open-source licensing (FUTO uses the Source First License v1.1, which restricts commercial redistribution) for the fastest path to a working, customizable swipe engine for personal daily-driver use.
