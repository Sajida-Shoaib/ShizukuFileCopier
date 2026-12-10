package com.example.shizukucopier;

import com.example.shizukucopier.IProgressCallback;

interface IFileService {
    // Shizuku requires this exact transaction number for destroy().
    // AIDL rule: if one method has an id, ALL methods must have an id.
    void destroy() = 16777114;

    // Each entry: name SEP isDir(1/0) SEP size SEP lastModified. First entry starts with "!ERR!" on error.
    List<String> listDirectory(String path, int offset, int limit) = 1;

    boolean makeDir(String path) = 2;

    // mode: 0 = overwrite, 1 = skip, 2 = keep both (rename). Returns false if a copy is already running.
    boolean startCopy(in List<String> sources, String destDir, int mode, IProgressCallback callback) = 3;

    void cancel() = 4;

    // Failed / skipped files with reasons, in pages.
    List<String> getFailures(int offset, int count) = 5;
}
