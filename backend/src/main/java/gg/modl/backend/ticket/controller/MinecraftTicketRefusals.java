package gg.modl.backend.ticket.controller;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;

final class MinecraftTicketRefusals {
    static final String TICKET_NOT_FOUND = "Ticket not found";
    static final String REPORT_NOT_FOUND = "Report not found";
    static final String ALREADY_LINKED_CODE = "ALREADY_LINKED";
    static final String ALREADY_LINKED = "Ticket is already linked to a Minecraft account";

    private MinecraftTicketRefusals() {
    }

    static ResourceNotFoundException ticketNotFound() {
        return new ResourceNotFoundException(TICKET_NOT_FOUND);
    }

    static ResourceNotFoundException reportNotFound() {
        return new ResourceNotFoundException(REPORT_NOT_FOUND);
    }

    static ConflictException alreadyLinked() {
        return new ConflictException(ALREADY_LINKED, ALREADY_LINKED_CODE);
    }
}
