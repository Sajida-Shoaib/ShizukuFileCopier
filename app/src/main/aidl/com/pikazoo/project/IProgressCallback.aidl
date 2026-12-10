package com.pikazoo.project;

// Called by the Shizuku process to tell the app how the job is going.
oneway interface IProgressCallback {
    void onProgress(int percent, int files, String current);
    void onFinished(boolean ok, int files, int failed, String message);
}
