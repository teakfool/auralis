# Auralis — Personal AI Audiobook Studio for Android

**Auralis** turns your personal PDFs, EPUBs, Word documents, Markdown notes, and plain-text books into a refreshing, Audible-caliber audiobook experience backed by Plex-style local library management.

## Highlights (V1)

- **Substantial Book Uploads (500 MB default, configurable up to 1 GB):** Streaming page-by-page PDF ingestion (Apache PDFBox-Android) and streaming ZIP/XML parsing for EPUB & DOCX keep memory low even on 1,000+ page books.
- **Pluggable AI Voiceover Models:**
  - **Google Gemini 3.8 Flash TTS (`gemini-3.8-flash-tts`)** — Studio-quality expressive storytelling across 30 curated voices + Extended Voice Library, 130+ languages, and `speech_metadata.style` mood direction.
  - **Google Gemini 3.8 Flash-Lite TTS (`gemini-3.8-flash-lite-tts`)** — Fast, economical high-throughput narration for long PDFs and textbooks.
  - **On-Device Neural Packs (Kokoro-82M / Piper ONNX)** — Privacy-first offline architecture ready for local voice packs.
  - **Instant Offline Voice (Android System TTS)** — Works immediately out of the box with zero API key setup.
- **Offline Audio Cache & N+1 Prefetching:** Synthesized WAV passages are cached on disk with LRU eviction (configurable up to 4 GB) so rewinding and offline commutes cost zero extra API calls.
- **Plex-Style Local Library:** Storage Access Framework folder sync (`ACTION_OPEN_DOCUMENT_TREE`), custom Collection shelves, Favorites, metadata editor, search, and generated tactile cover art.
- **Audible-Style Player & Deep Personalization:**
  - 4 curated refreshing Material 3 themes (*Sunlit Sage*, *Nordic Mist*, *Warm Paper*, *Twilight Indigo*)
  - Synchronized Read-Along transcript view
  - Variable speed (0.5x–3.0x), pitch tuning, custom Rewind/Forward skip intervals, paragraph pause timing
  - Sleep Timer (10–60 min or End of Chapter) with gentle 10-second fade-out
  - Procedural background soundscapes (*Gentle Rain*, *Fireside Warmth*, *Quiet Library*, *Morning Breeze*)
  - Timestamped Bookmarks & Clips

## Building & Testing Locally

```bash
# Run V1 internal unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```
