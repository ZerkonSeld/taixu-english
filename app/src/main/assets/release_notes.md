# TaiXu v0.17.0 Release Notes

> **Current version**: v0.17.0  
> **Environment**: Android 10+ · arm64-v8a (PRoot Linux sandbox + AI pairing)

---

### ✨ New features

- **On-device offline translation**: deep integration of Google ML Kit on-device offline translation, with automatic language detection and offline model download progress; accurate two-way translation with no API key.
- **Material You wallpaper colors**: full support for Android dynamic wallpaper colors with live refresh, while keeping free switching between the "Liquid Glass" frosted theme and the native "Material You" theme.
- **Agent Harness architecture upgrade**:
  - Adopts industry best practices: fault-tolerant editing, Prompt Caching, vision passthrough and clean retries.
  - Adds `.agents/skills` discovery, content retention on stop, and a Prompt Cache toggle with custom TTL.
  - Implements Split-Turn role bridging and mechanical summary file footprints, filling in optional engineering capabilities.
  - Fixes the 512MB out-of-memory (OOM) caused by embedded escaping in compaction snapshots and loading all branches.
  - Always outputs a normalized `content` field and smartly filters UI-only skill suggestions.
  - Simplifies the `history_read` tool parameter schema and aligns it precisely with history search.

### 🐛 Bug fixes

- **Terminal and connectivity**: mDNS switched to on-demand discovery, eliminating the frequent `NSD_PICKER` error popup on Android 17.
- **Chat experience**: message bubbles support long-press text selection and one-tap copy; refined corner fit and padding of the model usage progress bar.
- **UI layout stability**: found and fixed several list items growing abnormally tall and text wrapping/squeezing, keeping layouts balanced on compact and foldable screens.
- **Model config**: removed the forced thinking-language setting; the model now adapts to the instruction context on its own.

### ⚡ Build and engineering

- Debug builds automatically reuse Release signing parameters when a signing key is configured, avoiding mismatched debug and release signatures.
- Architecture layering: the Markdown rendering engine moved down to the shared components layer; the update dialog and About log now fully support rich text preview.
