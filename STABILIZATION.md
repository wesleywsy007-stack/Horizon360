# Horizon 360 v0.5 – stability lab

Classic uses the v0.3 direct timestamp-matched roll. Precision adds a bounded symmetric filter only when both sides of the time window exist; fast movements bypass the extra correction. Flow 3D adds experimental bounded optical-axis translation, not a full perspective warp or true rolling-shutter correction. Native EIS is separate from 360° lock and only works if exposed by the legacy camera API.

References (independent implementation, no copied library code):
- https://github.com/gyroflow/gyroflow
- https://github.com/casiez/OneEuroFilter
- https://research.google/blog/fused-video-stabilization-on-the-pixel-2-and-pixel-2-xl/
- https://developer.android.com/reference/android/graphics/SurfaceTexture

Device test required. Start at HD / 8 Mbps and compare modes on the same walk and rotation.