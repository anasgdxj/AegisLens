# AegisLens Visual Shield — Engineering Specification

## Product decision

The primary visual-protection policy is to blur every image or video frame in which a woman is detected, regardless of clothing or whether the scene is otherwise explicit. The feature is intended as a user-controlled personal content filter, not as an identity system.

## Current implementation status

The current application does **not** implement this policy system-wide.

- `MediaClassifier.kt` currently contains a color/contrast heuristic. Skin-tone and saturation ratios are not a reliable way to detect a woman and must not be presented as such.
- `GeminiVisionMediaClassifier` uploads the selected bitmap to a remote model. It is opt-in in the existing media inspector and is not suitable as a silent, continuous screen-monitoring backend.
- `AegisAppGuardService` only observes foreground package names. It does not inspect pixels.
- The current inspector can analyze user-selected media and an in-app browser viewport; it does not continuously protect arbitrary third-party app screens.

## Required architecture

1. **Explicit capture consent**
   - Use Android MediaProjection only after the system capture-consent dialog.
   - Run capture in a foreground service with the required mediaProjection foreground-service type and a persistent notification.
   - Stop immediately when the user ends the session, revokes projection, or disables the feature.
   - Never start capture silently at boot or from Accessibility events.

2. **On-device visual inference**
   - Use a documented, locally executed detector/classifier with an explicitly reviewed model license.
   - The model must be evaluated on diverse images before release. Do not infer gender from skin-tone color heuristics.
   - Do not upload screenshots, frames, crops, or embeddings to Firebase/Gemini or any remote endpoint.
   - If the detector cannot confidently classify a frame, expose a configurable conservative fallback; do not claim certainty.

3. **Redaction**
   - Convert model detections to screen-coordinate regions, accounting for capture scaling and rotation.
   - Apply blur to detected regions. If the model only returns frame-level classification, blur the entire frame rather than fabricate bounding boxes.
   - Keep the redaction surface separate from the capture pipeline and handle rotation, app transitions, secure windows, and projection termination.
   - Do not claim protection over secure/DRM surfaces or apps that block capture.

4. **User controls**
   - One explicit Start/Stop Protection control.
   - Clear active-capture indicator and persistent notification.
   - Local-only processing disclosure, model status, and last-frame processing status.
   - Sensitivity and allow-list controls; allow-list must not silently disable protection globally.
   - Existing app-blocking and DNS features remain separate controls.

## Release acceptance criteria

- No capture starts without Android MediaProjection consent.
- No image/frame data is sent over the network during visual protection.
- Unit tests cover coordinate transforms, confidence thresholds, and redaction-region clamping.
- Instrumented tests cover start, stop, rotation, projection revocation, and service destruction.
- A benchmark set reports recall/precision and false-positive rates across skin tones, lighting, ages, camera angles, and image styles. Do not ship a gender-specific claim if the model cannot meet a published threshold.
- The release manifest and foreground-service notification accurately disclose screen capture.
- The feature is not marked ACTIVE until capture, inference, and redaction are all running.

## Important platform limits

MediaProjection requires explicit user approval and can be blocked or blanked by secure/DRM content. Android does not provide an unrestricted API for silently reading or overlaying every third-party app. The feature must degrade visibly and honestly when capture is unavailable.

## Implementation sequence

1. Select and license-audit an on-device model suitable for the stated classification policy.
2. Add the consent-driven MediaProjection foreground service and frame pipeline.
3. Integrate model inference and coordinate-aware blur redaction.
4. Add lifecycle, privacy, and device-compatibility tests.
5. Expose the feature in the dashboard and diagnostics.
6. Build, verify release signing, and test on a physical Android device before claiming completion.
