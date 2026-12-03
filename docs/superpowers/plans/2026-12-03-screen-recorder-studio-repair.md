# Screen Recorder Studio — repair sequence

> Execution: native implementation by ChatGPT; user requested autonomous work and one subsystem at a time.

## Goal
Repair the recurring facecam, floating controls, export, recording-quality, drawing, permission/lifecycle, and UI defects without destabilizing working full-display capture.

## Global constraints
- Preserve full-display MediaProjection capture.
- Keep the existing white/light default theme, charcoal surfaces, coral-red accent, and Plus Jakarta Sans typography.
- Keep facecam window draggable and camera session ownership in FacecamOverlayService.
- Keep the recording pill compact: microphone, brush, facecam, pause/resume, stop; no timer and no close button on facecam preview.
- Never silently downgrade an explicit recording/export quality.
- Keep export user-initiated; GIF is the only animated export mode and remains rewarded-ad gated.
- Do not claim device behavior is verified by CI.

## Ordered repair slices

### 1. Facecam toolbar options
- Add a facecam options popup from the recording toolbar icon.
- Give users explicit Facecam On/Off, Circle, and Rectangle (4:3) choices.
- Style popup with the app's light Material palette and coral accent, not the translucent floating-pill palette.
- Persist shape and active state consistently; reconfigure the camera overlay only when needed.
- Add focused policy tests and run the complete CI workflow.

### 2. Floating controls restoration
- Compare current implementation with the earlier known-good revisions before editing.
- Fix tap-versus-drag recognition, center-preserving resize, stable window bounds, nearest-edge docking, opacity, and automatic visibility after permission return.
- Remove excessive overshoot/bounce; keep a restrained spring/fade and persist the nearest-edge position.
- Preserve drag-only removal target semantics.
- Add pure policy tests for position/docking where practical.

### 3. Export path
- Remove the broken vertical/Shorts crop workflow from the user-facing export flow.
- Keep original video unchanged; add explicit export/share action and prevent duplicate library entries.
- Keep GIF as a separate rewarded-ad-gated action.
- Verify MediaStore ownership, output URI publication, and RecordingRepository de-duplication before changing code.

### 4. Recording quality
- Verify requested resolution, encoder-selected dimensions, bitrate, frame rate, and VirtualDisplay dimensions share one effective capture configuration.
- Preserve exact explicit preset behavior where hardware supports it; reject unsupported presets clearly instead of silently downgrading.
- Test 720p < 1080p < 2K < 4K bitrate/size policy and hardware capability boundaries.

### 5. Drawing, microphone, and lifecycle
- Ensure brush/eraser only attach during recording and always detach on stop/error.
- Make microphone UI reflect service state and report failed toggles.
- Audit permission return, MediaProjection consent, foreground service ordering, notification actions, and overlay watchdog races.

### 6. UI consistency and release readiness
- Apply Impeccable native Android audit to light/dark themes, touch targets, motion, and navigation.
- Preserve the current visual identity; no emoji decoration, gradients-as-placeholder, or unrelated redesign.
- Run tests, lint, debug/staging builds and release bundle validation where signing material is available.
- Record physical-device tests still required on the Galaxy A31.

## Review focus
- Permission denied/revoked while overlay is visible.
- Facecam toggled rapidly while recording starts/stops.
- Rotation and display-inset changes while bubble is dragged.
- Low storage and encoder rejection during capture/export.
- Export completion while library refreshes.
- Microphone permission/state changing while capture service is alive.
