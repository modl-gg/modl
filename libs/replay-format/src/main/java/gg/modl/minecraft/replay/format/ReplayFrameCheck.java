package gg.modl.minecraft.replay.format;

interface ReplayFrameCheck {
    ReplayFrameCheck NONE = new ReplayFrameCheck() {
        @Override
        public void accept(byte[] frame) {
        }

        @Override
        public void acceptEnd(byte[] frame) {
        }

        @Override
        public void finish() {
        }
    };

    void accept(byte[] frame) throws ReplayFormatException;

    void acceptEnd(byte[] frame) throws ReplayFormatException;

    void finish() throws ReplayFormatException;
}
