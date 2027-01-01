package gg.modl.backend.ticket.repository;

import gg.modl.backend.ticket.data.TicketStatus;

public record ThreadSize(int replies, TicketStatus status, boolean locked, int playerCharacters, int staffCharacters) {
}
