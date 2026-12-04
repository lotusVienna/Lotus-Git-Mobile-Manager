# Release and in-app update procedure

1. Build a release APK using the same release keystore for every version.
2. Increment both `versionCode` and `versionName` in `app/build.gradle.kts`.
3. Create a GitHub Release in `lotusVienna/Lotus-Git-Mobile-Manager`.
4. Use a tag such as `v1.0.1`.
5. Attach the signed APK to the release.
6. Publish the release.
7. In the installed app, open Home and tap **检查应用更新**.
8. Download the APK, then tap **安装已下载的更新**.

The app selects the first `.apk` file attached to the latest GitHub Release.
Do not attach debug APKs to production releases.
