package com.example.shizukucopier;

import com.example.shizukucopier.IProgressCallback;

interface IFileService {
    // Shizuku requires this exact transaction number for destroy().
    void destroy() = 16777114;

    // Each entry: name SEP isDir(1/0) SEP size SEP lastModified. First entry starts with "!ERR!" on error.
    List<String> listDirectory(String path, int offset, int limit);

    boolean makeDir(String path);

    // mode: 0 = overwrite, 1 = skip, 2 = keep both (rename). Returns false if a copy is already running.
    boolean startCopy(in List<String> sources, String destDir, int mode, IProgressCallback callback);

    void cancel();

    // Failed / skipped files with reasons, in pages.
    List<String> getFailures(int offset, int count);
}
