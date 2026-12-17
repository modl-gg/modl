package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.core.text.ChatText;

public final class StaffActionDenied extends Exception {
    private static final long serialVersionUID = 1L;

    private final transient ChatText reason;

    public StaffActionDenied(ChatText reason) {
        super(reason.plainText(), null, false, false);
        this.reason = reason;
    }

    public ChatText reason() {
        return reason;
    }
}
