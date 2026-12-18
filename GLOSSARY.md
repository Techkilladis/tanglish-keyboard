# Tanglish Keyboard

A personal mobile keyboard designed for seamless English and **Tanglish** typing, **Slide Typing**, and adaptive vocabulary learning.

## Language

**Script Mode**:
The toggleable output setting that controls whether **Tanglish** input commits in Latin letters or Tamil script.
_Avoid_: Language switch, keyboard mode

**Romanized Mode**:
A **Script Mode** where English words, **Tanglish** words, and custom acronyms all output in Latin letters.
_Avoid_: English mode, Latin mode

**Transliteration Mode**:
A **Script Mode** where phonetic Latin input is converted into Tamil script output (for example, `vanakkam` to `வணக்கம்`).
_Avoid_: Tamil mode, translation mode

**Tanglish**:
Tamil words and expressions written phonetically using Latin letters.
_Avoid_: Tamil-English, slang

**Saurashtra**:
Saurashtra words and expressions written phonetically using Latin letters, learned into the **Lexicon** via tap-typing or the Personal Dictionary without transliteration.
_Avoid_: Saurashtra script, transliterated Saurashtra

**Lexicon**:
The unified, code-mixed vocabulary of English words, **Tanglish** words, **Saurashtra** words, and custom acronyms used simultaneously for suggestions and **Slide Typing**.
_Avoid_: Dictionary, wordlist, database

**Slide Typing**:
Continuous finger-glide input across keys that matches a gesture path against entries in the **Lexicon**, outputting Latin script in **Romanized Mode** or Tamil script in **Transliteration Mode**.
_Avoid_: Swipe typing, gesture typing, glide typing

**Learned Word**:
A **Tanglish** word, acronym, or custom term promoted into the **Lexicon** after repeated typing outside sensitive fields, preserving the user's preferred casing.
_Avoid_: Custom word, user word, saved word

**Word-Pair Context**:
Local frequency data tracking which words commonly follow another word, used to rank next-word **Candidates** and **Slide Typing** matches for **Tanglish** and code-mixed phrases.
_Avoid_: Bigram, N-gram, phrase model

**Candidate**:
A word or phrase option presented on the suggestion strip from tap typing or **Slide Typing**, which the user can accept or dismiss.
_Avoid_: Prediction, completion

**Literal Fallback**:
A raw Latin-script **Candidate** kept on the suggestion strip during **Transliteration Mode** so English words and acronyms can be inserted without switching **Script Mode**.
_Avoid_: Raw text, English fallback
