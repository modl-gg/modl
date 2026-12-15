package gg.modl.backend.update.install;

public interface StagingProgress {
    StagingProgress SILENT = new StagingProgress() {
        @Override
        public void downloaded(int percent) {
        }

        @Override
        public void preparing() {
        }
    };

    void downloaded(int percent);

    void preparing();
}
