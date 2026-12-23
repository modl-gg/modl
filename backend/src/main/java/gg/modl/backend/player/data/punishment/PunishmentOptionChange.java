package gg.modl.backend.player.data.punishment;

public record PunishmentOptionChange(PunishmentToggleOption option, boolean enabled) {
    public boolean endsAltBlocking() {
        return option == PunishmentToggleOption.ALT_BLOCKING && !enabled;
    }

    public boolean changesMuteChannels() {
        return option == PunishmentToggleOption.VOICE;
    }

    public PunishmentModificationType modificationType() {
        return switch (option) {
            case ALT_BLOCKING -> enabled
                ? PunishmentModificationType.SET_ALT_BLOCKING_TRUE
                : PunishmentModificationType.SET_ALT_BLOCKING_FALSE;
            case STAT_WIPE -> enabled
                ? PunishmentModificationType.SET_WIPING_TRUE
                : PunishmentModificationType.SET_WIPING_FALSE;
            case VOICE -> enabled
                ? PunishmentModificationType.SET_VOICE_MUTE_TRUE
                : PunishmentModificationType.SET_VOICE_MUTE_FALSE;
        };
    }
}
