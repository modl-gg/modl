package gg.modl.backend.imports.service;

import gg.modl.backend.imports.data.ImportEnding;

public interface ImportFileIntake {
    boolean awaitsFile(String jobId);

    boolean claim(String jobId);

    boolean keepReceiving(String jobId);

    boolean isReceiving(String jobId);

    boolean accept(String jobId);

    void reopen(String jobId);

    void refuse(String jobId, ImportEnding ending);
}
