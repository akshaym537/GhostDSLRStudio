# Ghost DSLR Private AI Backend

This service is intended to run on infrastructure controlled by the app owner. The Android app will connect to this server over HTTPS.

## Privacy requirements

- Do not send user photos or prompts to third-party AI APIs.
- Do not persist uploaded photos by default.
- Process uploaded image bytes in memory and delete temporary files after each job.
- Do not log image bytes, prompts, authorization tokens, or personal metadata.
- Require an owner-managed API token and HTTPS outside a trusted private network.
- Keep model weights and inference services on the owner's server.
- Provide an explicit privacy notice in the Android app before the first upload.

## Planned request flow

1. The user selects a photo and writes an edit instruction.
2. The app shows which self-hosted server will receive the image and asks for confirmation.
3. The app sends the image and prompt to this backend over HTTPS.
4. The backend runs the configured local image-editing model.
5. The backend returns the edited image bytes.
6. The app previews the result and saves it only when the user chooses Save.

## Model integration status

The Android app currently has no connected AI model or backend. This folder documents the private-server contract before connecting an inference engine. Do not present AI editing as working until a real self-hosted model has been installed, configured, and tested end-to-end.

## Deployment decision still required

Choose a server you control (for example, your own PC that stays online or a VPS under your account). The server address and model hardware determine the deployment and model choice. Do not put private API keys in the Android source code or Git repository.
