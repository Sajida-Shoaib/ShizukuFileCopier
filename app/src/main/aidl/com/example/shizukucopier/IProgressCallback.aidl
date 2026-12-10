package com.example.shizukucopier;

// Called by the privileged process to tell the app how the copy is going.
oneway interface IProgressCallback {
    void onProgress(boolean scanning, int total, int done, String current, long bytesCopied, long bytesTotal);
    void onFinished(int copied, int skipped, int failed, boolean cancelled);
}
