package gg.modl.backend.ticket.settings;

import gg.modl.backend.ticket.settings.QuickResponseSettings.Category;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record UpdateQuickResponsesRequest(
    @NotNull
    @Size(max = QuickResponseSettings.MAX_CATEGORIES)
    List<@Valid Category> categories
) {}
