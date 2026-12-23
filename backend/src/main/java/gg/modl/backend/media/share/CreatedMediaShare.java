package gg.modl.backend.media.share;

public record CreatedMediaShare(MediaShare share, String token, String url) {
    @Override
    public String toString() {
        return "CreatedMediaShare[id=" + share.id() + "]";
    }
}
