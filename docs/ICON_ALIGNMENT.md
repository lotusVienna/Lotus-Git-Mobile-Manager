# LGM Icon Alignment Correction

This package corrects the optical alignment of the LGM foreground mark for Android adaptive icons.

- The complete white LGM mark, including the three speed lines, is shifted downward by 32 px on the 1024 x 1024 adaptive-icon canvas.
- The wordmark is the visual priority; the lower speed lines remain attached and are not removed.
- The adaptive-icon background remains solid purple (#6800E0).
- Legacy launcher densities (mdpi through xxxhdpi) are regenerated from the same corrected artwork.
- App version and update/release workflow are unchanged.

Android launchers may apply their own icon mask and scaling, so final appearance should be verified after installing a newly built APK.
