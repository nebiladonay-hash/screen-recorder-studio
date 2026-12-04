# Screen Recorder Studio: facecam menu, export copy, and floating overlay correction

## Acceptance
- When facecam is off, tapping the home-card camera icon opens only the Circle / Rectangle 4:3 picker. Selecting a shape persists it and enables facecam through the existing permission and service path. When facecam is on, tapping that same icon turns it off immediately; there is no separate off menu item.
- Recent recordings copy distinguishes the automatically saved original from a separately user-initiated, quality-selected MP4 export. The existing VIDEO_EXPORT reward flow remains the gate when ads are enabled and retains the existing no-ad fallback while ads are disabled. GIF remains separate. Encoders and MediaStore pipeline are not changed.
- Floating menu expansion/collapse preserve the compact launcher's absolute screen position and saved edge. The action fan moves inward; existing no-bounce nearest-edge drag/docking is preserved. Collapse restores the exact compact origin and opacity.
- Overlay permission is launched and returned through the registered Activity Result contract; the pending-enable preference remains a process-recreation fallback. The idle overlay service is started with the foreground-service API.
- Floating root window is explicitly transparent and cannot request behind-window dimming.
- Facecam camera capture, preview transform, size policy and gestures are untouched.

## Implementation boundary
MainActivity owns the selector and permission result route. FloatingRadialMenu owns edge-relative fan presentation. FloatingControlsController owns WindowManager origin and alpha. A pure geometry policy owns resize anchoring. Export encoders, FacecamOverlayService and capture services are not redesigned.

## Verification
- Add pure unit tests for left/right expansion anchors and exact collapse restoration.
- Run JVM unit tests, Android lint, debug/staging/release APK and debug AAB through the Android Actions workflow.
- Review the full diff. Physical Galaxy A31 checks remain required for permission return, overlay transparency, repeated expand/collapse and touch pass-through; CI cannot establish those runtime behaviors.
