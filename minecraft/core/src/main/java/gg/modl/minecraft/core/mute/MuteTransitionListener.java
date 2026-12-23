package gg.modl.minecraft.core.mute;

@FunctionalInterface
public interface MuteTransitionListener {
    void onMuteTransition(MuteTransition transition);
}
