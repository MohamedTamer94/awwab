# Browser music filter

An optional add-on in Awwab's browser: it removes music (instruments) from videos and audio and keeps the voices. Sung vocals may stay. Everything runs on the phone.

Status: implemented 2026-11-18, unit tests pass; tested on a phone 2026-11-21 (Honor 400, Galaxy A13 32-bit). Shipped as **experimental** (labelled «تجريبية» in the browser menu) until the licence check below is closed.

## How it works

```
Page (GeckoView, built-in add-on)                       App (Kotlin)
─────────────────────────────────                       ────────────
music-tap.js (page world, document_start)
  wraps addSourceBuffer / appendBuffer / abort /
  changeType / timestampOffset / createObjectURL
        │ MessagePort
music.js (content script)
  ── sb / ap (base64) / ab / ct / to / gone / ph ──►  MusicPort (one per frame, GeckoView Port)
                                                          MusicStream (one per audio SourceBuffer)
                                                            WebmDemuxer / Mp4Demuxer → AudioDecoder (MediaCodec)
                                                            → mono 48 kHz Timeline (16-bit, 1 s pages)
                                                          MusicEngine: 1–3 worker threads, one Dpdf each
                                                            picks the next window from the playhead forward
  ◄──────────── win {id, s, pcm int16 base64} ──────
  plays windows with Web Audio, in sync with video.currentTime;
  the video's own sound goes through a gain of 0;
  the video waits while < 0.3 s is ready, goes on at 1.5 s
```

- **Windows:** windows start on a 1 s grid and are 4 s long, with 1 s of warm-up audio before each, because the model starts fresh. They cross-fade over 20 ms. Up to 15 s are filtered ahead of the playhead (30 s before 2026-11-20: less work is lost to a seek or leaving). Right after a start or a seek, 1 s windows get the video going sooner.
- **Model:** DPDFNet, streaming. `Dpdf.kt` is a port of Music Filter's Rust engine: Vorbis window, STFT, model, inverse STFT and overlap-add. It runs one ORT session per thread with intra-op threads = 1. The output is shifted back by the model's delay (1964 samples at 48 kHz, 800 at 16 kHz). The 16 kHz model runs between zero-phase 48↔16 kHz filters.
- **Tiers:** the first switch-on downloads `dpdfnet2_48khz_hr` and times 200 hops on one thread. If a hop takes 3 ms or less and the phone has 8 or more cores, it downloads `dpdfnet8_48khz_hr`. If it takes more than 7.5 ms, it downloads the 16 kHz `dpdfnet2`. Files come from Hugging Face, pinned to commit `dd6818d`, and are checked by SHA-256.
- **Decoding:** Android's MediaCodec. The Opus pre-skip and pre-roll are handled in `AudioDecoder`: the decoder is told there are none, and the code drops 80 ms after a jump, as Music Filter does. AAC (usually 44.1 kHz) goes through a windowed-sinc resampler.
- **Muxed buffers:** some players use one SourceBuffer for picture and sound. These are tapped too when their MIME type names an audio codec, and only the sound track is read. All of their bytes cross the bridge, though.
- **Memory:** the app keeps PCM from 3 min behind to 10 min ahead of the playhead. It forgets which windows are done once they are 50 s behind. The page keeps windows for 60 s behind.
- **Failure:** the original audio never plays while the filter is on. These cases mute the video and show a short notice:
  - a codec it can't read
  - a missing model
  - waiting more than 30 s
  - plain (non-MSE) media
- **Not a protection:** it switches on and off at once from the browser menu, and the tab reloads. It is stored in `browser_settings` (`music`, `music_model`), next to the ad blocker.

## Battery (2026-11-20, Honor DNY-NX9, debug build)

Measured with the same video, 3 minutes each: all browser processes used 204% of one core with the filter off and 308% with it on (+104). CPU temperature rose 1.1 °C off, 2.9 °C on. The model itself is about 60-70% of a core.

**The 16 kHz model is not lighter.** `dpdfnet2` took about 0.63 s of compute per second of audio, the same as the full-band `dpdfnet2_48khz_hr` (0.57-0.67), and it re-filters 1 s of warm-up per window, with no continuous lane. It also sounded choppier. An automatic switch to it (warm phone, low battery) was built and removed for that reason. **ONNX Runtime settings don't help** (same phone, 400 hops, `dpdfnet2_48khz_hr`, one thread): default 8.9 ms per hop (8.2 in the model run), XNNPACK 1 thread 10.4 ms, XNNPACK 2 threads 9.6 ms, NNAPI 38-42 ms (output matches within 98 dB SNR). Cost cuts must lower the compute itself: an int8 model, or skipping quiet stretches.

Kept: 15 s read-ahead, native base64 in the page scripts, a throttled debug log. Not yet re-measured.

## Verified

- `DpdfTest`: the FFT against a naive DFT. The engine against the Python reference from the model bake-off: 68.6 dB SNR (full band) and 68.5 dB (16 kHz). This test runs only with `AWWAB_MUSIC_TESTDATA=/mnt/data/build-tmp/awwab-music-proto/testdata`.
- `DemuxTest`: WebM/Opus, fMP4/AAC and fMP4/Opus fixtures made by ffmpeg, pushed in random chunk sizes. It checks frame counts, timestamps, the codec config, and an abort followed by a new init segment.
- GeckoView 159's extension schema accepts `world: "MAIN"` in an MV2 content script.
- The debug APK builds. ONNX Runtime adds 7.1 MB to the download (18 MB installed, arm64).

## To check on a phone

1. On YouTube (m.youtube.com), measure start and seek delays, look for pauses mid-video, check sync with lips, and test ads and the next video.
2. Test an MP4/AAC site, such as an hls.js player.
3. Autoplay: whether the AudioContext starts without a tap. The page shows "tap the screen" if it doesn't.
4. Check that MediaCodec's Opus decoder accepts `csd-1` and `csd-2` set to 0, and the AAC decoder's output timing. Placement uses a running count, with output timestamps only to detect jumps.
5. Watch memory and battery over a 30-minute video.

## Open points

- **Licence:** DPDFNet's training data isn't stated in its model card. Check it against the "no weights trained on research-only data" rule before a release.
- **Plain media files** (`<video src=…mp4>`) are muted, not filtered. Next step: the app fetches and demuxes the file (non-fragmented MP4 needs a `stbl` reader).
- **Live streams and the live fallback** (prototype modes F/G) are not built.
- **Playback speed other than 1×** plays the filtered audio at that rate, so the pitch changes.
- **APK size:** a reduced-ops ONNX Runtime build with only DPDFNet's ops would cut most of the 18 MB.
- The page to app bridge sends base64 JSON: about 22 KB/s in for Opus and about 128 KB/s out. This is fine for audio-only buffers. Muxed buffers carry the video bytes too.

## Files

- `app/src/main/java/app/awwab/browser/music/`: `Dpdf`, `Fft`, `Demux` (`WebmDemuxer`, `Mp4Demuxer`), `AudioDecoder`, `Resampler` (+ `Rate3`), `Timeline` (+ `Ranges`), `MusicStream`, `MusicEngine` (+ `Job`), `MusicPort`, `Music` (settings, download, speed check)
- `app/src/main/java/app/awwab/browser/MusicDialogs.kt`: the first-time dialog and setup progress
- `app/src/main/assets/extensions/awwab/music-tap.js` and `music.js`
- Prototype, bake-off and reference audio: `/mnt/data/build-tmp/awwab-music-proto/` (`HANDOFF.md`)
