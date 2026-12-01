# Horizon 1.0 beta
- Existing camera and Studio preserved. Settings > Foto nativa or long press FOTO opens native still camera.
- Largest standard JPEG/RAW dimensions advertised by Camera2, not guaranteed 200 MP. RAW via DngCreator, HDR/NIGHT via Android 12+ vendor extensions when exposed. No custom multiframe fusion.
- Audio AAC capture, stereo request with mono fallback, voice-oriented mono source. Remux without reencoding video. Slow motion intentionally silent. Sync approximate until measured on device.
- Audio Studio extracts full original audio track to M4A, not AI source separation. No OpenAI API call, no remote upload. 
- Diagnostics shows frame rate and thermal status. Original motion engine preserved; professional 3D/rolling-shutter correction, HDR video, LUT import, manual exposure and instrumented performance testing remain pending.
