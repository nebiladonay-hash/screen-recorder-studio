# Facecam Preview Orientation Implementation Plan

> **For agentic workers:** Use the Superpowers TDD workflow and execute each step independently. Do not modify facecam sizing, gestures, camera selection, or service ownership in this pass.

**Goal:** Correct the facecam TextureView preview orientation and center-crop for the current display rotation while preserving Circle and Rectangle 4:3 window behavior.

**Architecture:** Keep Camera2 and the existing TextureView pipeline. Extract the orientation/scale calculation into a pure policy with JVM tests, apply that policy in FacecamOverlayService, and refresh the transform when the default display rotates—including 180-degree changes that do not necessarily trigger a size callback.

**Tech Stack:** Kotlin, Android Camera2, TextureView, Matrix, DisplayManager, JUnit.

**Spec:** Existing FacecamOverlayService contract and the user's facecam acceptance requirements stored in the Screen Recorder Studio project knowledge. No camera capture or overlay lifecycle redesign is in scope.

## Global Constraints

- Preserve the existing front-camera Camera2 pipeline and service lifecycle.
- Preserve both Circle and Rectangle · 4:3 shapes, pinch resizing, one-finger dragging, and persisted size.
- Do not add an X/close control to the facecam preview.
- Do not change camera selection, output resolution, or capture session ownership.
- Do not claim Galaxy A31 runtime verification from CI.
- Keep the change isolated from PR #10 and do not merge or modify the implementation branch directly.

## Review Focus

- Front sensor orientation 270° in portrait and landscape display rotations.
- Front and back facing sign handling in relative-rotation calculation.
- Sensor orientation 0° and 180° special cases.
- Circle (1:1) and Rectangle (4:3) preview crops without stretching.
- A 180° display rotation that does not trigger a layout-size change.
- Pinch resizing while the camera preview is active.

---

### Task 1: Add a pure, tested TextureView transform policy

**Files:**
- Create: `app/src/main/java/com/screenrecorderstudio/app/capture/FacecamPreviewTransformPolicy.kt`
- Test: `app/src/test/java/com/screenrecorderstudio/app/capture/FacecamPreviewTransformPolicyTest.kt`

**Interfaces:**
- Produces `FacecamPreviewTransformPolicy.calculate(viewWidth: Float, viewHeight: Float, bufferWidth: Int, bufferHeight: Int, sensorOrientationDegrees: Int, displayRotationDegrees: Int, isFrontFacing: Boolean): Transform`.
- `Transform` contains `scaleX: Float`, `scaleY: Float`, and `displayRotationDegrees: Int`.

- [ ] Write tests first for relative rotation and matrix scale using hand-derived expected values for front 270°/portrait, front 270°/landscape, back 90°/portrait, sensor 0°, and invalid dimensions.
- [ ] Run the new JVM test and verify it fails because the policy does not exist.
- [ ] Implement the policy using Android's Camera2 TextureView rotation/scale guidance: TextureView accounts for sensor orientation; the app additionally applies display rotation and orientation-aware scaling.
- [ ] Run the focused JVM test and the complete JVM test suite.
- [ ] Commit the policy and tests.

### Task 2: Apply the transform to the existing facecam preview

**Files:**
- Modify: `app/src/main/java/com/screenrecorderstudio/app/capture/FacecamOverlayService.kt`

**Interfaces:**
- Consumes `FacecamPreviewTransformPolicy.calculate(...)` from Task 1.
- Retains the existing `TextureView`, Camera2 session, shape, sizing, and touch contracts.

- [ ] Store the selected camera's `SENSOR_ORIENTATION` and `LENS_FACING` when configuring the preview.
- [ ] Replace the current aspect-only scale with the policy's scale and display-rotation matrix.
- [ ] Reapply the transform after TextureView layout/size changes.
- [ ] Register a DisplayManager listener while the service is alive and reapply the transform on default-display changes, including 180° changes; unregister it in `onDestroy`.
- [ ] Run the complete JVM test suite, Android lint, debug/staging/release assembly, and AAB validation through GitHub Actions.
- [ ] Review the complete diff and record device-only acceptance tests separately.

## Device Acceptance (required before calling the facecam fixed)

- Galaxy A31 / Android 12: portrait Circle, portrait Rectangle 4:3, landscape rotation, reverse landscape, 180° rotation.
- Verify the face is upright, not stretched, and remains centered after pinch resizing.
- Verify camera feed continuity after resize and display rotation.
- Verify drag still moves the preview and no X/close button appears.
