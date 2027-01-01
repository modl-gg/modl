package gg.modl.backend.infrastructure.exception;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.failure.DuplicateRowException;
import gg.modl.backend.database.failure.ReferenceViolationException;
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.database.failure.UnstorableTextException;
import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.infrastructure.overload.Refusals;
import gg.modl.backend.infrastructure.overload.RequestBodyRefusedException;
import gg.modl.backend.infrastructure.proto.ProtoFieldViolation;
import gg.modl.backend.infrastructure.proto.ProtoValidationException;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.ticket.access.PublicVerificationProtoMapper;
import gg.modl.backend.ticket.access.RecordAccessRequiredException;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.FieldViolation;
import gg.modl.proto.modl.v1.RetryMetadata;
import gg.modl.proto.modl.v1.TicketVerificationRequiredResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
@Slf4j
@RequiredArgsConstructor
public class GlobalExceptionHandler {
    private static final String INVALID_DATA_MESSAGE = "Invalid data provided.";
    private static final String CONFLICT_MESSAGE = "The request conflicts with an existing record.";
    private static final String DATABASE_BUSY_CODE = "DATABASE_BUSY";
    private static final long MILLIS_PER_SECOND = 1000;
    private static final int NAMED_VIOLATIONS = 3;
    private static final int MAX_CAUSE_DEPTH = 10;

    private final RepeatedFailures repeatedFailures = new RepeatedFailures();
    private final ProtobufErrorResponseWriter protobufErrorResponseWriter;

    @ExceptionHandler(RecordAccessRequiredException.class)
    public ResponseEntity<?> handleRecordAccessRequired(RecordAccessRequiredException ex, HttpServletRequest request) {
        TicketVerificationRequiredResponse body = PublicVerificationProtoMapper.toVerificationRequiredResponse(
            ex.getRecordId(), ex.getEmailHint(), ex.userMessage());
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            return ErrorBodies.protobuf(ResponseEntity.status(ex.getStatus()), body);
        }
        return ErrorBodies.json(ResponseEntity.status(ex.getStatus()), body);
    }

    @ExceptionHandler(RetryableApplicationException.class)
    public ResponseEntity<?> handleRetryable(RetryableApplicationException ex, HttpServletRequest request) {
        Optional<Duration> retryAfter = ex.retryAfter();
        if (retryAfter.isEmpty()) {
            return handleApplicationException(ex, request);
        }
        return respondRetryingAfter(request, ex.getStatus(), ex.getMachineCode(), ex.userMessage(), retryAfterSeconds(retryAfter.get()));
    }

    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<?> handleFieldValidation(FieldValidationException ex, HttpServletRequest request) {
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            ApiError.Builder error = apiError(ex.getStatus(), ex.getMachineCode(), ex.userMessage());
            ex.problems().forEach(problem -> error.addFieldViolations(FieldViolation.newBuilder()
                .setField(problem.field())
                .setMessage(problem.message())
                .setCode(problem.code())));
            return protobufError(ex.getStatus(), error.build());
        }
        return ErrorBodies.json(ResponseEntity.status(ex.getStatus()),
            ErrorResponseDTO.of(ex.getStatus().value(), ex.userMessage(), ex.getMachineCode()).withFieldViolations(ex.problems()));
    }

    @ExceptionHandler(BaseApplicationException.class)
    public ResponseEntity<?> handleApplicationException(BaseApplicationException ex, HttpServletRequest request) {
        return respond(request, ex.getStatus(), ex.getMachineCode(), ex.userMessage());
    }

    @ExceptionHandler({DuplicateRowException.class, ReferenceViolationException.class})
    public ResponseEntity<?> handleRowConflict(RuntimeException ex, HttpServletRequest request) {
        log.debug("Row conflict for {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(request, HttpStatus.CONFLICT, "CONFLICT", CONFLICT_MESSAGE);
    }

    @ExceptionHandler(ConcurrentUpdateException.class)
    public ResponseEntity<?> handleConcurrentUpdate(ConcurrentUpdateException ex, HttpServletRequest request) {
        log.debug("Concurrent update for {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(request, HttpStatus.CONFLICT, "CONFLICT", "The record was changed by another request. Try again.");
    }

    @ExceptionHandler(StaleClientVersionException.class)
    public ResponseEntity<?> handleStaleClientVersion(StaleClientVersionException ex, HttpServletRequest request) {
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            return protobufError(HttpStatus.CONFLICT, "CONFLICT", ex.userMessage());
        }
        return ErrorBodies.json(ResponseEntity.status(HttpStatus.CONFLICT), Map.of(
            "status", HttpStatus.CONFLICT.value(),
            "error", ex.userMessage(),
            "message", ex.userMessage(),
            "code", "CONFLICT",
            "currentVersion", ex.currentVersion()
        ));
    }

    @ExceptionHandler(ValueTooLongException.class)
    public ResponseEntity<?> handleValueTooLong(ValueTooLongException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", ex.userMessage());
    }

    @ExceptionHandler(UnstorableTextException.class)
    public ResponseEntity<?> handleUnstorableText(UnstorableTextException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", ex.userMessage());
    }

    @ExceptionHandler(DatabaseBusyException.class)
    public ResponseEntity<?> handleDatabaseBusy(DatabaseBusyException ex, HttpServletRequest request) {
        log.debug("Database busy for {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return respondRetryingAfter(request, HttpStatus.SERVICE_UNAVAILABLE, DATABASE_BUSY_CODE,
            "The server is busy. Try again shortly.", retryAfterSeconds(ex.retryAfter()));
    }

    @ExceptionHandler(DatabaseUnavailableException.class)
    public ResponseEntity<?> handleDatabaseUnavailable(DatabaseUnavailableException ex, HttpServletRequest request) {
        Optional<Duration> retryAfter = ex.reason().retryAfter();
        if (retryAfter.isPresent()) {
            return respondRetryingAfter(request, HttpStatus.SERVICE_UNAVAILABLE, ex.code(), ex.userMessage(),
                retryAfterSeconds(retryAfter.get()));
        }
        return respond(request, HttpStatus.SERVICE_UNAVAILABLE, ex.code(), ex.userMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<?> handleMissingParam(
        MissingServletRequestParameterException ex,
        HttpServletRequest request
    ) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", "Missing required parameter: " + ex.getParameterName());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<?> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", "Invalid value for parameter: " + ex.getName());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<?> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", INVALID_DATA_MESSAGE);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", fieldErrorMessage(ex));
    }

    private static String fieldErrorMessage(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + " " + error.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining("; "));
        return invalidDataMessage(details);
    }

    private static String fieldErrorMessage(List<ProtoFieldViolation> violations) {
        return invalidDataMessage(violations.stream()
            .limit(NAMED_VIOLATIONS)
            .map(violation -> (violation.fieldPath() + " " + violation.message()).strip())
            .collect(Collectors.joining("; ")));
    }

    private static String invalidDataMessage(String details) {
        return details.isEmpty() ? INVALID_DATA_MESSAGE : "Invalid data provided: " + details + ".";
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<?> handleHandlerMethodValidation(
        HandlerMethodValidationException ex,
        HttpServletRequest request
    ) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", INVALID_DATA_MESSAGE);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleNotReadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return RequestBodyRefusedException.in(ex)
            .<ResponseEntity<?>>map(refused -> refuseBody(refused, request))
            .orElseGet(() -> respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", INVALID_DATA_MESSAGE));
    }

    private ResponseEntity<?> refuseBody(RequestBodyRefusedException refused, HttpServletRequest request) {
        return refused.isOverload()
            ? respondRetryingAfter(request, refused.status(), refused.code(), refused.userMessage(), Refusals.RETRY_AFTER_SECONDS)
            : respond(request, refused.status(), refused.code(), refused.userMessage());
    }

    @ExceptionHandler(InvalidParameterException.class)
    public ResponseEntity<?> handleInvalidParameter(InvalidParameterException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", INVALID_DATA_MESSAGE);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<?> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Unsupported media type");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<?> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", "Not acceptable");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> handleMethodNotSupported(
        HttpRequestMethodNotSupportedException ex,
        HttpServletRequest request
    ) {
        return respond(request, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "HTTP method not supported: " + ex.getMethod());
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<?> handleNoHandlerFound(NoHandlerFoundException ex, HttpServletRequest request) {
        return respond(request, HttpStatus.NOT_FOUND, "NOT_FOUND", UnknownEndpoint.message(ex.getHttpMethod(), ex.getRequestURL()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<?> handleNoResourceFound(NoResourceFoundException ex, HttpServletRequest request) {
        if (log.isDebugEnabled()) {
            log.debug("No resource found for {} {}", request.getMethod(), ex.getResourcePath());
        }
        return respond(request, HttpStatus.NOT_FOUND, "NOT_FOUND", UnknownEndpoint.message(request.getMethod(), request.getRequestURI()));
    }

    @ExceptionHandler(ProtoValidationException.class)
    public ResponseEntity<?> handleProtoValidation(ProtoValidationException ex, HttpServletRequest request) {
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            ApiError.Builder error = ApiError.newBuilder()
                .setStatusCode(400)
                .setCode("INVALID_ARGUMENT")
                .setMessage(ex.userMessage());
            ex.getViolations().stream()
                .map(violation -> FieldViolation.newBuilder()
                    .setField(violation.fieldPath())
                    .setMessage(violation.message())
                    .setCode(violation.ruleId())
                    .build())
                .forEach(error::addFieldViolations);
            return protobufError(HttpStatus.BAD_REQUEST, error.build());
        }
        List<FieldProblem> problems = ex.getViolations().stream()
            .map(violation -> new FieldProblem(violation.fieldPath(), violation.message(), violation.ruleId()))
            .toList();
        return ErrorBodies.json(ResponseEntity.badRequest(),
            ErrorResponseDTO.of(400, fieldErrorMessage(ex.getViolations()), "INVALID_ARGUMENT").withFieldViolations(problems));
    }

    @ExceptionHandler(Exception.class)
    public @Nullable ResponseEntity<?> handleGenericException(Exception ex, HttpServletRequest request) {
        if (causedByDisconnect(ex)) {
            log.debug("The client of {} {} disconnected before the answer was complete", request.getMethod(), request.getRequestURI());
            return null;
        }
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.resolve(errorResponse.getStatusCode().value());
            if (status == null) {
                status = HttpStatus.INTERNAL_SERVER_ERROR;
            }
            if (status.is4xxClientError()) {
                log.debug("Client error {} for {} {}", status.value(), request.getMethod(), request.getRequestURI());
            } else {
                logOnce("Server error from framework exception", ex);
            }
            String code = HttpErrorMapping.machineCode(status);
            String message = status.is4xxClientError() ? status.getReasonPhrase() : "An internal error occurred";
            return respond(request, status, code, message);
        }

        logOnce("Unhandled exception", ex);
        return respond(request, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL", "An internal error occurred");
    }

    private void logOnce(String message, Exception ex) {
        if (repeatedFailures.isNew(ex)) {
            log.error(message, ex);
        } else {
            log.debug(message, ex);
        }
    }

    private static boolean causedByDisconnect(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cause instanceof ClientAbortException || cause instanceof AsyncRequestNotUsableException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private ResponseEntity<?> respond(HttpServletRequest request, HttpStatus status, String code, String message) {
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            return protobufError(status, code, message);
        }
        return ErrorBodies.json(ResponseEntity.status(status), ErrorResponseDTO.of(status.value(), message, code));
    }

    private ResponseEntity<?> respondRetryingAfter(HttpServletRequest request, HttpStatus status, String code, String message,
                                                   long seconds) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
        if (protobufErrorResponseWriter.shouldWriteProtobuf(request)) {
            return ErrorBodies.protobuf(response, apiError(status, code, message)
                .setRetryMetadata(RetryMetadata.newBuilder().setRetryAfterSeconds(seconds).setRetryAfterMs(seconds * MILLIS_PER_SECOND))
                .build());
        }
        return ErrorBodies.json(response, ErrorResponseDTO.of(status.value(), message, code).retryingAfter(seconds));
    }

    private static long retryAfterSeconds(Duration retryAfter) {
        long millis = Math.max(0, retryAfter.toMillis());
        return Math.max(1, (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND);
    }

    private ResponseEntity<Object> protobufError(HttpStatus status, String code, String message) {
        return protobufError(status, apiError(status, code, message).build());
    }

    private static ApiError.Builder apiError(HttpStatus status, String code, String message) {
        return ApiError.newBuilder()
            .setStatusCode(status.value())
            .setCode(code)
            .setMessage(message);
    }

    private ResponseEntity<Object> protobufError(HttpStatus status, ApiError error) {
        return ErrorBodies.protobuf(ResponseEntity.status(status), error);
    }
}
