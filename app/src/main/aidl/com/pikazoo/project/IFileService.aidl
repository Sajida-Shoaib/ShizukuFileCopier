package com.pikazoo.project;

import com.pikazoo.project.IProgressCallback;

interface IFileService {
    // Shizuku requires this exact transaction number for destroy().
    // AIDL rule: if one method has an id, ALL methods must have an id.
    void destroy() = 16777114;

    // Extracts assets/<assetName> of the app APK at apkPath into destDir.
    // requiredDir must already exist (the game data folder), otherwise nothing is written.
    // Returns false if a job is already running. Result comes through the callback.
    boolean extractAsset(String apkPath, String assetName, String destDir, String requiredDir, IProgressCallback callback) = 1;
}
