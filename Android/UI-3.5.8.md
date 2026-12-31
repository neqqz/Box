# Box 3.5.8 UI comparison

Reference [custom ROM support PQC APK](https://github.com/jegly/Box/releases/download/3.5.8/Box_v3.5.8_custom-rom-support_PQC.apk), version code 52, SHA-256 `909d66f653206bdb0723d27d9c27e2e441cf7b2601b24d1518a4126d9cb2af5e`. Fork baseline `fe486f7`.

## Static checks

JADX 1.5.3 decoded the resources and both DEX files in fallback mode. The APK uses obfuscated Compose code. All 80 fonts matched byte for byte. Of 357 source strings and 326 APK strings in the default values directory, 263 shared names had matching text after normalizing Android quoting and escapes. All 11 same-named drawable XML files had matching pathData lists. This check excludes colors, transforms and adaptive icon composition.

The scan covered 176 Kotlin files under ui, rag and customtasks or containing @Composable. It compared literal Text arguments against the DEX string pool. A match can occur on another screen. A missing literal can result from splitting a paragraph, string interpolation, optimization or a fork-specific feature. This check cannot establish visual parity.

## Device checks still needed

| Area | Expected result |
| --- | --- |
| Face recognition | Switch between Photo, Live, Saved and Add. Deny camera access, retry and switch cameras through Settings. Enable mesh and percentages. Check that leaving Live releases the camera. Enroll a sample from Add, then verify it appears in Saved and can be deleted. |
| Documents | Import a PDF or text file with +. Check date and chunk count. Search for text and delete the document. The fork still shows matching chunks and lacks the full reference document chat flow. |
| Themes | Change Catppuccin flavor and accent, then Dracula accent. Check that labels track selection. |
| Box Assist | Check More (0.20), Balanced (0.30) and Fewer, surer (0.45) after reopening. Existing nonstandard values should remain until a preset is selected. |
| Nano, prompts and TTS | Check scrolling in Device requirements with large text, chat placeholder, Save prompt dialog and Supertonic placeholder. |
| Remaining screens | Compare home cards, model management, chat, image editing, generation, speech, translation, benchmark and custom tasks side by side in both themes. Check narrow layouts, dialogs, loading and error states. |

The fork retains extra web search controls and image editing actions. No screenshots or runtime behavior were verified. Local Gradle configuration stopped at the missing Android SDK before Kotlin compilation.

## Image editors in the custom ROM PQC build

Reference SHA-256 `909d66f653206bdb0723d27d9c27e2e441cf7b2601b24d1518a4126d9cb2af5e`.
Run `python3 tools/map_ui_states.py /path/to/jadx/sources/defpackage` on JADX 1.5.3
fallback output to reproduce [the alias table](tools/ui-3.5.8.tsv).
Pass an optional second argument (an empty output directory) to export renamed
JADX listings with field annotations for reading. These listings are not buildable Kotlin.
The table distinguishes Kotlin state names and fields recovered from string
formatting from inferred class roles. It is a partial map, without R8 line numbers.

| Feature | Reference in fallback output | Behavior |
| --- | --- | --- |
| Erase | IlIo11lOII L4fb, O1Oi10, I0Iolooi | Center crop to 512² before painting, 36 px brush, PNG under Pictures/LocalDiffusion |
| Background | I1liOilllO, I1liOoi, I1i1o00 | 2048 px limit, U²-Net, DST_IN and optional trim. Fork keeps the last nontransparent row and column |
| Upscale | OO00l1Il L2e7, lIOoi00O | 1024 px limit, 128 px tiles, 112 px stride, 4× output |
| Restore | OO00l1Il L6af, l1IooI | 2048 px limit, 256 px tiles, 224 px stride |

The fork pads narrow tiles and clips output to the working image. The Erase
overlay stores coverage in alpha instead of a separate black-on-white bitmap.
Comparisons above concern processing and UI state. Pixel parity needs device tests.
