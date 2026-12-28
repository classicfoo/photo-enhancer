# Photo Enhance

Standalone Android utility: Android document picker, automatic natural adjustments, before/after preview, original pixel dimensions, save a high-quality copy to Pictures/Photo Enhance, or deliberately overwrite writable JPEG/PNG documents. No camera permissions or publishing. Android may disallow overwrite for read-only cloud/gallery providers; copy is always available. Original is backed up before an in-place replacement.

Offline mode estimates a bounded tone/colour plan. Optional AI mode uses a one-time owner-authenticated setup token, sends a metadata-free reduced preview via HTTPS to the user's VPS, receives bounded numeric adjustments, and edits the full-resolution image locally. Failure falls back to a clearly labelled offline adjustment. No full-resolution photo is sent to the server. APK releases compile on GitHub-hosted runners, signed with a persistent dedicated debug key.
