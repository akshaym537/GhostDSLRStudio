# Private AI API Contract

Base URL: owner-configured HTTPS endpoint.

## GET /health

Returns service readiness only. It must not expose secrets, filesystem paths, model credentials, or user data.

## POST /v1/edits

Content type: multipart/form-data

Headers:
- Authorization: Bearer <owner-managed-token>

Fields:
- image: one user-selected image
- prompt: edit instruction
- mode: optional edit mode identifier

Successful response:
- Content-Type: image/jpeg or image/png
- Body: edited image bytes

Error responses:
- 401 when the owner token is missing or invalid
- 413 when the configured upload size limit is exceeded
- 415 for unsupported image formats
- 422 for invalid prompt or image input
- 503 when the local model is unavailable

## Privacy and operational rules

- Never forward image or prompt data to external model providers.
- Validate image signatures and decoded dimensions, not only filename extensions.
- Enforce upload-size and inference-time limits on the server.
- Keep request bodies and authorization headers out of logs.
- Do not retain source or result images after the response unless the user explicitly enables a separately disclosed history feature.
- Use HTTPS and rotate the owner-managed token if it is exposed.
- The Android client must not embed a shared server secret in the APK. Use per-device credentials or an owner-controlled login/token provisioning flow.
