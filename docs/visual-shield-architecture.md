# AegisLens Visual Shield — Engineering Specification

## Product decision

The user selected a conservative people-redaction policy: pixelate every person detected on screen, regardless of gender, clothing, or context. The feature is a user-controlled personal content filter, not a gender or identity classifier.

## Implemented pipeline

- AegisVisualShieldService requests and consumes a user-approved Android MediaProjection session.
- Capture runs in a foreground service declared as mediaProjection, with a persistent notification and a visible Stop action.
- Frames are sampled at a bounded rate and processed in memory on a worker thread.
- PersonDetectionEngine uses MediaPipe Tasks Vision and the INT8 EfficientDet-Lite0 COCO model. It filters detections to the COCO person category and returns bounding boxes.
- Detected regions are pixelated locally and sent to the existing AccessibilityService only for display in a non-interactive TYPE_ACCESSIBILITY_OVERLAY.
- No screen frame, crop, detection result, or embedding is sent to Gemini, Firebase, or another remote endpoint by this pipeline.
- The detector model is fetched during CI from the pinned model URL and checked against a SHA-256 digest before packaging.

## Required user setup

1. Enable the AegisLens Accessibility service in Android settings. It does not retrieve accessibility window content or read screen text; it is used for the non-interactive overlay and existing foreground-package guard.
2. Start Visual Shield from the dashboard.
3. Approve the Android screen-capture consent dialog for each new capture session.
4. Keep the persistent foreground-service notification visible while protection is active. The user or Android system can stop projection at any time.

## Known limitations

- COCO person detection is probabilistic. It can miss small, occluded, distant, low-light, stylized, or unusual depictions of people and can produce false positives.
- It detects the generic person category, not every possible human depiction, and does not classify gender.
- Secure/DRM windows may be blank or unavailable to MediaProjection. Some apps can prevent capture or overlay display.
- Overlay alignment and performance must be verified on physical devices, especially during rotation, multi-window capture, display scaling, and rapid app transitions.
- The current redaction is pixelation, not a true optical blur of the underlying third-party surface.
- The frame interval is intentionally bounded to reduce CPU and battery load; fast-moving content may appear between processed frames.

## Privacy and lifecycle requirements

- Never start capture silently at boot or from Accessibility events.
- Stop capture and release ImageReader, VirtualDisplay, MediaProjection, detector, frame bitmaps, and overlay patches when the user stops, Android revokes projection, or Accessibility overlay service is disabled/interrupted.
- Do not persist captured frames or crops.
- If inference fails after a frame has been captured, use full-frame pixelation for that frame as a conservative fallback.
- Never claim protection is active until the detector and capture display have initialized successfully.

## Release acceptance criteria

- CI downloads the exact model and verifies its SHA-256 before building.
- CI tests, lint, debug build, signed release build, and merged-manifest audit all pass.
- Verify the release certificate matches the established upload key.
- Physical-device tests must cover consent grant/denial, Stop action, Android projection status-chip stop, screen lock, rotation, app-window selection, overlay availability, false positives/negatives, and memory/battery behavior.
- Confirm the package remains update-compatible and versionCode increases for each release.

## Platform boundary

MediaProjection requires explicit user approval and can be blocked or blanked by secure/DRM content. Android does not provide an unrestricted API for silently reading or overlaying every third-party app. No universal-coverage claim is permitted.
