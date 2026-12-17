# AI Voiceover Models & Large-Book Architecture

## Why Kokoro-82M ONNX (Sherpa-ONNX) Instead of Python on Android?

For a native Kotlin / Jetpack Compose Android audiobook app, **Kokoro-82M ONNX via Sherpa-ONNX (`sherpa-onnx-2.0.4.aar`)** is dramatically superior to embedding Python:

- **Zero Python/PyTorch Bloat:** Embedding Python + PyTorch Mobile adds 180–400 MB to the APK and introduces heavy cold-start memory spikes. Sherpa-ONNX runs Kokoro-82M directly in native C++ via ONNX Runtime JNI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) with built-in `espeak-ng` phonemization.
- **On-Demand Model Packs:** Users download the **98 MB** INT8 quantized `kokoro-int8-en-v0_19` pack (11 US/UK voices) or **126 MB** `kokoro-int8-multi-lang-v1_0` pack (53 speakers) right inside Voice Studio — keeping the base APK lean while running 100% offline on flights and commutes.
- **Uniform Media3 Pipeline:** Both Kokoro-82M ONNX and Gemini 3.8 TTS output standard 24 kHz WAV files stored in `AudioChunkCache`, so ExoPlayer handles variable speed (0.5x–3.0x), seeking, lock-screen controls, sleep fade-out, and ambient mixing identically across every engine.

---

## Complete Multi-Engine Stack

| Tier | Model / Engine | Best For | Key Strengths | Offline? |
| :--- | :--- | :--- | :--- | :--- |
| **1. Default Offline Neural** | **Kokoro-82M ONNX** (`kokoro-int8-en-v0_19` / `kokoro-int8-multi-lang-v1_0`) | Everyday private listening, commutes, flights, zero API bills | 11 US/UK studio-trained voices (*Bella, Sarah, Nicole, Sky, Adam, Michael, Emma, Isabella, George, Lewis, Heart*) or 53 multilingual voices running natively via Sherpa-ONNX C++ | Yes (100%) |
| **2. Flagship Cloud Studio** | **Google Gemini 3.8 Flash TTS** (`gemini-3.8-flash-tts`) | Expressive fiction, memoirs, dramatic acting | 30 curated studio voices + Extended Voice Library (`GET /v1beta/voices`), 130+ languages, `speech_metadata.style` acting & pacing control, direct 24 kHz WAV output | Cached after 1st listen |
| **3. Bulk Cloud Workhorse** | **Google Gemini 3.8 Flash-Lite TTS** (`gemini-3.8-flash-lite-tts`) | 500-page PDFs, textbooks, research papers | Same `v1beta/interactions` schema as Flash TTS, faster & more economical across 100+ languages | Cached after 1st listen |
| **4. Zero-Setup Fallback** | **Android System TTS** | Instant playback right after install | Built into every Android device; guarantees playback never stalls before Kokoro downloads or when offline | Yes (100%) |

---

## Kokoro-82M English Speaker ID Mapping (`kokoro-int8-en-v0_19`)

| Speaker ID | Voice Key | Display Name | Accent | Best Paired With |
| :---: | :--- | :--- | :--- | :--- |
| `0` | `af` | Heart (Default) | US English | Balanced general narration |
| `1` | `af_bella` | Bella | US English | Fiction, memoirs, warm storytelling |
| `2` | `af_nicole` | Nicole | US English | Calm bedtime reading, poetry |
| `3` | `af_sarah` | Sarah | US English | Non-fiction, essays, everyday PDFs |
| `4` | `af_sky` | Sky | US English | Self-growth, bright morning reads |
| `5` | `am_adam` | Adam | US English | Thrillers, history, epic sci-fi |
| `6` | `am_michael` | Michael | US English | Biographies, business, conversational docs |
| `7` | `bf_emma` | Emma | UK English | Literary fiction, classics |
| `8` | `bf_isabella` | Isabella | UK English | Essays, reflections, gentle evening stories |
| `9` | `bm_george` | George | UK English | Documentaries, history, philosophy |
| `10` | `bm_lewis` | Lewis | UK English | Fantasy, adventure, long-form novels |

---

## Substantial Upload Limit Strategy (500 MB Default / Up to 1 GB)

- **Default ceiling:** `500 MB` per document (`FileSizePolicy.DEFAULT_MAX_FILE_SIZE_MB`), adjustable in **Personalize > Large Book Uploads** up to **1,024 MB (1 GB)**.
- **Low-memory streaming:** Documents over `50 MB` engage page-by-page extraction (`PDFBox-Android` single-page windows) and ZIP-entry filtering (`EPUB`/`DOCX` skip large embedded images/fonts during text extraction), preventing `OutOfMemoryError` on large illustrated PDFs.
- **Storage pre-flight:** Checks `StatFs` available device storage before indexing so imports fail gracefully with actionable guidance.
