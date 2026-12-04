package gg.modl.backend.auth.link;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;

public final class PanelLinkFailures {
    public static final String CODE_INVALID = "PANEL_LINK_CODE_INVALID";
    public static final String ALREADY_LINKED = "PANEL_LINK_ALREADY_LINKED";
    public static final String NOT_LINKED = "PANEL_LINK_NOT_LINKED";
    public static final String NOT_ONLINE = "PANEL_LINK_NOT_ONLINE";

    private PanelLinkFailures() {
    }

    public static ValidationException codeInvalid() {
        return new ValidationException("The link code is not valid or has expired", CODE_INVALID);
    }

    public static ConflictException alreadyLinked() {
        return new ConflictException("This Minecraft account is already linked to a panel account", ALREADY_LINKED);
    }

    public static ResourceNotFoundException notLinked() {
        return new ResourceNotFoundException("This Minecraft account is not linked to a panel account", NOT_LINKED);
    }

    public static ConflictException notOnline() {
        return new ConflictException("The player must be online to get a panel login link", NOT_ONLINE);
    }
}
