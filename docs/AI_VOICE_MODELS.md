# AI Voiceover Models & Large-Book Architecture

## Recommended AI Voiceover Stack for Auralis

Auralis uses a pluggable `TtsEngine` architecture so every listener can balance studio expressiveness, bulk speed, cost, and 100% offline privacy.

| Tier | Model / Engine | Best For | Key Strengths | Offline? |
| :--- | :--- | :--- | :--- | :--- |
| **1. Flagship Studio** | **Google Gemini 3.8 Flash TTS** (`gemini-3.8-flash-tts`) | Fiction, memoirs, expressive audiobooks | 30 curated studio voices + Extended Voice Library (`GET /v1beta/voices`), 130+ languages, `speech_metadata.style` acting & pacing control, Voice Design & multi-speaker dialogue, direct 24 kHz WAV output | Cached after 1st listen |
| **2. Bulk High-Volume** | **Google Gemini 3.8 Flash-Lite TTS** (`gemini-3.8-flash-lite-tts`) | 500-page PDFs, textbooks, research papers, daily reading | Same Interactions API schema as Flash TTS, lower latency and cost across 100+ languages | Cached after 1st listen |
| **3. 100% Private Local Neural** | **Kokoro-82M / Piper VITS (ONNX via Sherpa-ONNX)** | Flights, commutes, zero cloud cost, confidential local docs | 48–92 MB quantized ONNX voice packs running directly on Android CPU/NPU | Yes (100%) |
| **4. Zero-Setup Offline** | **Android System TTS** | Instant playback right after install with no API key | Built into every Android device; rendered to WAV for uniform Media3 speed/sleep-timer playback | Yes (100%) |

### Why Chunked Synthesis + Local WAV Caching Matters
- Books are divided into **sentence-bounded ~1,400-character passages** (~60–90s of audio).
- While Passage `N` plays in Media3 ExoPlayer, `TtsOrchestrator` automatically prefetches Passage `N+1` in the background.
- Every synthesized WAV file is stored in `AudioChunkCache` (SHA-256 keyed, configurable LRU cap up to 4 GB). Rewinding, bookmarking, or re-listening never triggers a duplicate API call.

## Substantial Upload Limit Strategy (500 MB Default / Up to 1 GB)

- **Default ceiling:** `500 MB` per document (`FileSizePolicy.DEFAULT_MAX_FILE_SIZE_MB`), adjustable in **Personalize > Large Book Uploads** up to **1,024 MB (1 GB)**.
- **Low-memory streaming:** Any document over `50 MB` switches to page-by-page extraction (`PDFBox-Android` single-page windows) and ZIP-entry filtering (`EPUB`/`DOCX` skip embedded high-res images/fonts during text extraction), preventing `OutOfMemoryError` on large illustrated PDFs.
- **Storage pre-flight:** Checks `StatFs` available storage before indexing so imports fail gracefully with helpful messaging rather than exhausting phone storage.
