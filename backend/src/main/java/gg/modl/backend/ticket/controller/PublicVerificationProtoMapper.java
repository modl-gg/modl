package gg.modl.backend.ticket.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import gg.modl.backend.ticket.service.RecordAccessRequiredException;
import gg.modl.backend.ticket.service.VerificationCodeSent;
import gg.modl.proto.modl.v1.PublicTicketVerificationRequestResponse;
import gg.modl.proto.modl.v1.PublicTicketVerificationResponse;
import gg.modl.proto.modl.v1.TicketVerificationRequiredResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;

public final class PublicVerificationProtoMapper {
    private PublicVerificationProtoMapper() {
    }

    public static TicketVerificationRequiredResponse toVerificationRequiredResponse(String recordId, @Nullable String emailHint, String message) {
        return TicketVerificationRequiredResponse.newBuilder()
            .setRequiresVerification(true)
            .setEmailHint(stringValue(emailHint))
            .setTicketId(stringValue(recordId))
            .setMessage(stringValue(message))
            .setStatus(HttpStatus.FORBIDDEN.value())
            .setError(HttpStatus.FORBIDDEN.getReasonPhrase())
            .setCode(RecordAccessRequiredException.CODE)
            .build();
    }

    public static PublicTicketVerificationRequestResponse toRequestVerificationResponse(VerificationCodeSent sent) {
        return PublicTicketVerificationRequestResponse.newBuilder()
            .setSuccess(true)
            .setMessage("Verification code sent")
            .setEmailHint(stringValue(sent.emailHint()))
            .setCodeLength(sent.codeLength())
            .build();
    }

    public static PublicTicketVerificationResponse toVerifyResponse(String token) {
        return PublicTicketVerificationResponse.newBuilder()
            .setSuccess(true)
            .setToken(stringValue(token))
            .setMessage("Verification successful")
            .build();
    }
}
