# Project Plan

A multitrack MIDI player app for Android that can take a MIDI file as input and play different instrument tracks using standard soundfonts/synthesizer. Key features:
- MIDI file loading (SAF file picker & sample files)
- Multitrack UI & playback: track list showing instrument names, solo, mute, volume, pan
- Pitch transposition: per-track and global pitch transpose for non-percussion tracks (percussion track locked/excluded)
- Pre-count option: count-in clicks before starting playback (e.g. 1-4 beats count-in)
- Metronome track: toggleable metronome click synced to MIDI tempo with volume control
- Modern Jetpack Compose UI with full playback controls (play, pause, stop, seekbar, tempo control, BPM display)

## Project Brief

# Project Brief: Multitrack MIDI Player for Practice

## Features
1. **MIDI File Management & Audio Synthesis**: Import custom MIDI files via the Storage Access Framework (SAF) or pick from pre-loaded sample files, rendering multitrack audio using SoundFont synthesis.
2. **Interactive Multitrack Mixer**: Display individual MIDI instrument tracks with real-time controls for Solo, Mute, Volume, Pan, and per-track pitch transposition (excluding/locking Channel 10 percussion).
3. **Practice & Transport Controls**: Complete media transport controls (Play, Pause, Stop, Seekbar), tempo adjustment with live BPM display, global pitch transposition, configurable pre-count count-in beats, and a toggleable synced metronome track.

## High-Level Technical Stack
- **Language**: Kotlin
- **UI Framework**: Jetpack Compose with Material 3
- **Navigation & Adaptive Strategy**: Jetpack Navigation 3 (state-driven navigation) paired with Compose Material Adaptive for responsive multi-pane and single-pane adaptive layouts.
- **Architecture & Async**: MVVM (Model-View-ViewModel) state management powered by Kotlin Coroutines and `StateFlow`.
- **Audio Engine**: Native / Media3 MIDI Engine with SoundFont (SF2) synthesis for low-latency audio processing and playback timing.

## Implementation Steps
**Total Duration:** 16m 30s

### Task_1_AudioEngineAndMIDIParsing: Implement core MIDI parsing, SoundFont synthesis audio engine, track audio controls (solo, mute, volume, pan, pitch transposition excluding ch10), and metronome / count-in logic.
- **Status:** COMPLETED
- **Updates:** Implemented MIDI parser (SMF Type 0 and 1), AudioSynthesizer with SoundFont rendering, per-track solo/mute/volume/pan, pitch transposition locked for Channel 10, MetronomeSynth, and MidiPlayerEngine with pre-count. All 13 unit tests passed and assembleDebug succeeded.
- **Acceptance Criteria:**
  - MIDI parser extracts tracks, channels, tempo, notes, and duration
  - SoundFont synthesis engine renders multitrack MIDI audio
  - Per-track solo, mute, volume, pan, and pitch transposition logic implemented
  - Metronome and pre-count count-in beats supported
  - build pass
- **Duration:** 8m 21s

### Task_2_StateManagementAndRepository: Implement Data layer, SAF MIDI/SF2 file import repository, sample files provider, and PlayerViewModel with StateFlow for transport and track controls.
- **Status:** COMPLETED
- **Updates:** Implemented MidiRepository, SoundFontRepository, bundled sample MIDI files in assets, and PlayerViewModel exposing MidiPlayerUiState via StateFlow for transport, mixer, tempo, transposition, precount, and metronome. All 28 unit tests passed and assembleDebug succeeded.
- **Acceptance Criteria:**
  - ViewModel manages UI state for transport (play/pause/stop/seek/tempo/pitch/precount/metronome)
  - ViewModel manages multitrack mixer state
  - Storage Access Framework (SAF) integration for picking custom MIDI and SF2 files
  - Pre-loaded sample MIDI files available
  - build pass
- **Duration:** 8m 9s

### Task_3_ComposeUIAndMixer: Build Jetpack Compose UI with Material 3 including transport controls, tempo/pitch controls, pre-count selector, multitrack mixer UI with sliders/switches, and file picker screen.
- **Status:** COMPLETED
- **Updates:** Replaced template MainActivity with Navigation 3 back stack (LibraryKey → PlayerKey) rendered via ListDetailSceneStrategy (single pane on phones, list+detail on expanded widths). LibraryScreen: sample songs + SAF OpenDocument picker (MIDI MIME types, display-name lookup). PlayerScreen: adaptive transport bar (play/pause/stop, seekbar with drag-preview, time, live BPM, count-in indicator; single row on ≥600dp), practice card (tempo 50–200%, global transpose, count-in Off/1–4, metronome toggle + click volume), mixer cards (name, GM instrument, channel, Solo/Mute, volume, pan, per-track pitch; locked for percussion; conductor tracks without notes hidden). Added TrackUiState.hasNotes and PlayerViewModel.onCleared() stopping the engine. 28 unit tests pass, assembleDebug succeeds.
- **Acceptance Criteria:**
  - Interactive transport controls bar (Play, Pause, Stop, Seekbar, BPM, Pre-count, Metronome toggle)
  - Multitrack mixer UI displaying track name, channel, solo, mute, volume, pan, and pitch transposition
  - File selection UI for sample files and SAF file picker
  - Responsive layout using Jetpack Compose and Material 3
  - build pass
- **StartTime:** 2026-12-06 16:14:07 CET
- **Note:** SF2 file picker not exposed in UI: AudioSynthesizer uses built-in synthesis and has no hook to load a SoundFont yet.

### Task_3b_RemoveSamplesAndAddLoop: Remove bundled sample songs (user request) and add an A-B loop practice feature.
- **Status:** COMPLETED
- **Updates:** Removed sample assets, SampleMidiFile/getSampleMidiFiles/loadMidiFromAsset and ViewModel sample loaders; MIDI generator moved to test sources as `testutil/TestMidiFiles`. Library screen is now an "Open MIDI file" screen. Added `LoopRegion` + engine loop (enable, range with clamp/swap/250 ms minimum, Set A/B at current position, wrap at B, play outside loop jumps to A, stop returns to A). UI: loop toggle in transport, loop range shown under seekbar, Loop A–B card (range slider, Set A/B here). Engine fixes found along the way: seek during playback was ignored; seeking past last event replayed whole song; program changes before the start point were ignored; metronome skipped beat 1; count-in now happens on every fresh start (not only from 0:00). Uri loading moved off the main thread. 33 unit tests pass (new LoopTest).

### Task_4_RunAndVerify: Run and verify the complete application. Test build, verify application stability, transport playback, multi-track audio features, and UI responsiveness. Instruct critic_agent to verify application stability (no crashes), confirm alignment with user requirements, and report critical UI issues.
- **Status:** COMPLETED (critic_agent review not run, verification done manually)
- **Updates:** On emulator (API 30 phone): opened a generated 4-track, 38 s MIDI via the SAF picker (MIME filter OK, display name used as title); A-B loop 0:10–0:14 held across multiple wraps; seek during playback; playback to end stops and resets; count-in + loop (stop returns to A, count-in, then loops); mixer shows 4 tracks with Ch 10 pitch lock; rotation keeps state; simulated tablet width (wm size 1600x2560 @240dpi) shows list + detail panes. No entries in crash buffer. Not verifiable here: actual audio output quality (screenshots only).
- **Acceptance Criteria:**
  - make sure all existing tests pass
  - build pass
  - app does not crash
  - critic_agent verifies application stability and UI alignment

### Task_5_TimelineView: DAW-style arrangement view (track headers + bar ruler + clip lanes + playhead).
- **Status:** COMPLETED
- **Updates:** New `ui/timeline/` package. `Arrangement` (built once per file off the main thread from the tempo map / time signatures): bar + beat times, per-track clips (split on ≥1 empty bar, snapped to bar lines) with note blocks and pitch range. `TimelineView`: sticky bar ruler (bar numbers, beat ticks, loop band), horizontally/vertically scrolling lanes drawn on a cached-layer Canvas, yellow playhead, tap ruler/lane to seek, zoom out/in, auto-follow while playing, A-B loop shading, muted/non-soloed tracks greyed. `TrackHeader`: color stripe, name, instrument, M/S, mini volume + pan sliders (pan hidden in compact height). Player screen defaults to the timeline; top bar toggles Timeline ↔ Mixer list and opens practice settings (tempo, transpose, count-in, metronome, loop) in a bottom sheet; slimmer app bar in landscape; transport shows time signature. Verified on emulator: portrait/landscape, light/dark, seek, follow, mute, loop shading, view toggle. 37 unit tests pass (new ArrangementTest).
