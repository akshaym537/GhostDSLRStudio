# Ghost DSLR Studio

Android photo-editor foundation for natural DSLR-style finishing.

## Working in this first milestone
- Select a photo using Android's system photo picker.
- Adjust exposure, contrast, saturation and warmth with live preview.
- View the original photo and reset adjustments.
- Export an edited JPEG to Pictures/GhostDSLRStudio.
- The source photo is not overwritten.

## Build
Run `gradle assembleDebug` or use the GitHub Actions workflow. The debug APK is uploaded as a workflow artifact.

## Planned, not yet implemented
Portrait segmentation, depth-aware background blur, hair-edge refinement, crop/rotation, preset packs, undo history and high-resolution export options. These are not represented as completed features in this milestone.
