package gg.modl.minecraft.replay.format;

public interface ReplayFrameCheck {
    ReplayFrameCheck NONE = new ReplayFrameCheck() {
        @Override
        public void accept(byte[] frame) {
        }

        @Override
        public void finish() {
        }
    };

    void accept(byte[] frame) throws ReplayFormatException;

    void finish() throws ReplayFormatException;
}
