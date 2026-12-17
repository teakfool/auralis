<div align="center">

<img src="docs/assets/auralis-hero-banner.jpg" alt="Auralis — Your Local Library. Spoken With Warmth." width="100%" />

<br />
<br />

# Auralis

### **Your Personal AI Audiobook Studio for Android**
*Turn your own PDFs, EPUBs, Word docs, Markdown notes, and books into a warm, Audible-grade listening experience — with Plex-style local shelves and 100% offline Kokoro-82M ONNX AI voices.*

<p>
  <a href="https://github.com/teakfool/auralis/releases/latest">
    <img src="https://img.shields.io/badge/Download_APK-v1.1.0-1B4D3E?style=for-the-badge&logo=android&logoColor=white" alt="Download Android APK" />
  </a>
  <a href="https://github.com/teakfool/auralis/actions">
    <img src="https://img.shields.io/badge/Android_CI-Kotlin_2.0_%2B_Compose-2D6A4F?style=for-the-badge&logo=kotlin&logoColor=white" alt="Android CI" />
  </a>
  <img src="https://img.shields.io/badge/On--Device_AI-Kokoro--82M_ONNX-D96B43?style=for-the-badge&logo=onnx&logoColor=white" alt="Kokoro-82M ONNX" />
  <img src="https://img.shields.io/badge/Cloud_AI-Gemini_3.8_TTS-3E6E7C?style=for-the-badge&logo=google&logoColor=white" alt="Gemini 3.8 TTS" />
  <img src="https://img.shields.io/badge/Max_Book_Upload-Up_to_1_GB-6B3E26?style=for-the-badge" alt="Up to 1 GB Uploads" />
</p>

<p>
  <a href="#-download--install-on-android">Download APK</a> •
  <a href="#-experience-auralis">UI Showcase</a> •
  <a href="#-ai-voiceover-engines-kokoro-82m-onnx--gemini-38-tts">AI Voice Engines</a> •
  <a href="#-large-book-streaming-architecture">500 MB–1 GB Uploads</a> •
  <a href="#-build-from-source">Build From Source</a>
</p>

</div>

---

## 📲 Download & Install on Android

Ready to test **Auralis v1.1.0** on your phone right now?

1. Head to the **[Latest GitHub Release](https://github.com/teakfool/auralis/releases/latest)** and download **`auralis-v1.1.0-debug.apk`**.
2. Tap the downloaded APK on your Android phone (Android 8.0 / API 26+) and allow installation from your browser/files app.
3. Open **Auralis** — two starter audiobooks are pre-loaded so you can press **Play** immediately!
4. Visit the **Voices** tab and tap **Install** on **Kokoro-82M INT8 (98 MB)** for 100% offline, studio-grade neural narration across 11 US & UK voices with verified `espeak-ng` G2P phonemization — no API key required.

---

## ✨ Experience Auralis

<div align="center">
  <img src="docs/assets/auralis-ui-showcase.jpg" alt="Auralis UI Showcase — Home Dashboard, Audiobook Player with Read-Along, and Voice Studio" width="100%" />
</div>

<br />

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🎧 Audible-Caliber Listening</h3>
      <ul>
        <li><strong>Instant-Start + 3-Chunk Background Queue</strong>: Opening 1–2 sentences play immediately while chunks <code>i+1</code>, <code>i+2</code>, and <code>i+3</code> pre-generate seamlessly in the background — plus 1-tap <strong>Buffer Chapter</strong> for flights</li>
        <li><strong>Per-Book Instant Resume Cache</strong>: Synthesized WAV passages live in <code>filesDir/audiobooks/{bookId}/</code> with exact Room millisecond + PDF page resume</li>
        <li><strong>Synchronized Read-Along Card</strong> showing the spoken passage &amp; PDF page in calm editorial serif typography</li>
        <li><strong>Precision Controls</strong>: 0.5x–3.0x speed, pitch tuning, custom Rewind/Forward jump intervals, and chapter drawer</li>
        <li><strong>Sleep Timer</strong> (10–60 min or End of Chapter) with gentle 10-second volume fade-out</li>
        <li><strong>Procedural Ambient Soundscapes</strong>: Gentle Rain, Fireside Warmth, Quiet Library, Morning Breeze</li>
        <li><strong>Timestamped Bookmarks &amp; Clips</strong> with personal notes</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>📚 Plex-Style Local Library</h3>
      <ul>
        <li><strong>Clean PDF Margin Cropping</strong>: <code>PDFTextStripperByArea</code> crops the top &amp; bottom 8% of every PDF page + strips repeating running headers and page numbers before text hits the phonemizer</li>
        <li><strong>Kokoro 510-Token Safe Chunking</strong>: Sentences split at ~150–240 words with runtime safety stitching so no word is ever clipped</li>
        <li><strong>Local Folder Sync</strong> via Android Storage Access Framework (<code>ACTION_OPEN_DOCUMENT_TREE</code>)</li>
        <li><strong>Substantial Book Uploads</strong>: <strong>500 MB default</strong>, adjustable up to <strong>1 GB (1,024 MB)</strong> per document (PDF, EPUB, DOCX, TXT, MD)</li>
        <li><strong>4 Refreshing Material 3 Themes</strong>: <em>Sunlit Sage</em>, <em>Nordic Mist</em>, <em>Warm Paper</em>, and <em>Twilight Indigo</em></li>
      </ul>
    </td>
  </tr>
</table>

---

## 🧠 AI Voiceover Engines (Kokoro-82M ONNX + Gemini 3.8 TTS)

Auralis runs a **native multi-engine voiceover studio** — choosing **Sherpa-ONNX C++ JNI** for **Kokoro-82M ONNX** instead of Python keeps the app fast, battery-friendly, and free from 300+ MB Python/PyTorch runtime bloat.

| Engine | Runtime / Model ID | Offline? | Voices & Strengths |
| :--- | :--- | :---: | :--- |
| **Kokoro-82M ONNX** *(Default)* | Native `sherpa-onnx` v2.0.4 (`kokoro-int8-en-v0_19` / `v1_0`) | **100% Offline** | **11 US & UK neural voices** (*Bella, Sarah, Nicole, Sky, Adam, Michael, Emma, Isabella, George, Lewis, Heart*) or **53 multilingual voices**. Zero API cost, complete privacy, downloaded in-app in 1 tap (98 MB). |
| **Gemini 3.8 Flash TTS** | Cloud REST `v1beta/interactions` (`gemini-3.8-flash-tts`) | Cached offline | Studio-directed acting via `speech_metadata.style`, 30+ curated studio voices (*Sulafat, Gacrux, Despina, Charon...*), Extended Voice Library, 130+ languages, native 24 kHz WAV output. |
| **Gemini 3.8 Flash-Lite TTS** | Cloud REST `v1beta/interactions` (`gemini-3.8-flash-lite-tts`) | Cached offline | High-throughput, economical cloud narration built for massive PDFs & textbooks across 100+ languages. |
| **Instant Offline Voice** | Android `TextToSpeech` -> WAV | **100% Offline** | Zero setup, zero download — works the very second you install the app and serves as an automatic resilience fallback. |

> Deep dive into model architecture, Kokoro speaker IDs, and caching: **[`docs/AI_VOICE_MODELS.md`](docs/AI_VOICE_MODELS.md)**

---

## 🏗️ Large-Book Streaming Architecture

Naive document readers crash on 200+ MB illustrated PDFs because they read entire files into RAM. Auralis streams every stage cleanly:

```mermaid
flowchart LR
    A["Local File / Synced Folder\n(PDF, EPUB, DOCX, TXT, MD\nup to 500 MB – 1 GB)"] --> B["FileSizePolicy\nStatFs + Low-Memory Mode"]
    B --> C["Streaming DocumentParser\nPage-by-Page PDFBox / ZIP XML"]
    C --> D["TextChunker\nChapter Detection + ~1,400-char\nSentence-Bounded Passages"]
    D --> E["Room SQLite Library\nBooks, Chapters, Chunks, Bookmarks"]
    E --> F["TtsOrchestrator\nN+1 Background Prefetch"]
    F --> G["Kokoro-82M ONNX\n(Sherpa-ONNX C++ JNI)"]
    F --> H["Gemini 3.8 Flash / Lite TTS\n(v1beta Interactions REST)"]
    F --> I["Android System TTS\n(Zero-Setup Fallback)"]
    G & H & I --> J["AudioChunkCache\nSHA-256 LRU WAV Disk Cache"]
    J --> K["Media3 ExoPlayer +\nMediaSessionService +\nProcedural Ambient Mixer"]
```

---

## 🛠️ Build From Source

### Prerequisites
- **JDK 17+** (tested with OpenJDK 21)
- **Android SDK 35** (`compileSdk = 35`, `minSdk = 26`)

> **Note:** Gradle automatically downloads `sherpa-onnx-2.0.4.aar` into `app/libs/` on first sync — no manual native compilation or Git LFS required!

```bash
# Clone the repository
git clone https://github.com/teakfool/auralis.git
cd auralis

# Run the complete V1 unit test suite (21 tests)
./gradlew testDebugUnitTest

# Build an installable debug APK
./gradlew assembleDebug
# Output -> app/build/outputs/apk/debug/app-debug.apk
```

---

## 🗺️ Roadmap

- [x] **V1.0** — Material 3 multi-theme UI, 500 MB–1 GB streaming PDF/EPUB/DOCX/TXT/MD ingestion, **native Kokoro-82M ONNX (Sherpa-ONNX) + in-app pack installer**, Gemini 3.8 Flash/Lite TTS, WAV LRU cache, Media3 background playback, sleep fade-out, bookmarks, procedural soundscapes
- [ ] **V1.1** — On-device OCR option for scanned image-only PDFs & embedded EPUB/PDF cover art extraction
- [ ] **V1.2** — Multi-speaker dialogue detection for fiction using Kokoro & Gemini 3.8 multi-speaker API
- [ ] **V1.3** — Optional Plex / Audiobookshelf / LAN WebDAV home-server sync

---

<div align="center">
  <sub>Built with Kotlin, Jetpack Compose, Material 3, Room, Media3, Apache PDFBox-Android, Sherpa-ONNX (Kokoro-82M), and Google Gemini 3.8 TTS.</sub><br />
  <sub>Released under the <a href="LICENSE">MIT License</a>.</sub>
</div>
