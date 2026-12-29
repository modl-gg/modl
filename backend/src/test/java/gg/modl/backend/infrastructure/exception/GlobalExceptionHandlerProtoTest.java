package gg.modl.backend.infrastructure.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.filter.RequestBodyTooLargeException;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.ticket.access.RecordAccessRequiredException;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.FieldViolation;
import gg.modl.proto.modl.v1.PlayerLoginRequest;
import gg.modl.proto.modl.v1.SimpleResponse;
import gg.modl.proto.modl.v1.TicketVerificationRequiredResponse;
import jakarta.servlet.RequestDispatcher;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.stereotype.Controller;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.validation.annotation.Validated;

class GlobalExceptionHandlerProtoTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProtoTestController())
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(
                new ProtoBinaryHttpMessageConverter(),
                new ProtoJsonHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter()
            )
            .build();
    }

    @Test
    void v3MalformedBinaryBodyReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/echo")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(new byte[] {0x7f, 0x00}))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertEquals("Invalid data provided.", error.getMessage());
    }

    @Test
    void v3UnsupportedContentTypeReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/echo")
                .contentType(MediaType.TEXT_PLAIN)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content("plain"))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(415, error.getStatusCode());
        assertEquals("UNSUPPORTED_MEDIA_TYPE", error.getCode());
    }

    @Test
    void v3NotAcceptableReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/not-acceptable")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(MediaType.APPLICATION_JSON)
                .content(SimpleResponse.newBuilder().setSuccess(true).build().toByteArray()))
            .andExpect(status().isNotAcceptable())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(406, error.getStatusCode());
        assertEquals("NOT_ACCEPTABLE", error.getCode());
    }

    @Test
    void v3ProtoValidationFailureReturnsBinaryApiErrorWithFieldViolations() throws Exception {
        PlayerLoginRequest invalidRequest = PlayerLoginRequest.newBuilder()
            .setMinecraftUuid("not-a-uuid")
            .setUsername("invalid name")
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/player-login")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(invalidRequest.toByteArray()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertEquals(
            Set.of("minecraft_uuid", "username"),
            error.getFieldViolationsList().stream().map(FieldViolation::getField).collect(Collectors.toSet()));
    }

    @Test
    void v1ProtoValidationFailureNamesTheFieldsAndTheirRules() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/public/player-login")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content("{\"minecraftUuid\":\"not-a-uuid\",\"username\":\"invalid name\"}"))
            .andExpect(status().isBadRequest())
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("INVALID_ARGUMENT", error.code());
        assertEquals(Set.of("minecraft_uuid", "username"),
            error.fieldViolations().stream().map(FieldProblem::field).collect(Collectors.toSet()));
        assertTrue(error.fieldViolations().stream().noneMatch(problem -> problem.code().isEmpty()));
        assertTrue(error.message().startsWith("Invalid data provided: "), error.message());
        assertTrue(error.message().contains("minecraft_uuid ") && error.message().contains("username "), error.message());
        assertFalse(error.message().contains("not-a-uuid") || error.message().contains("invalid name"), error.message());
    }

    @Test
    void anIllegalArgumentIsAFaultOfTheServer() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/illegal-argument").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isInternalServerError())
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("INTERNAL", error.code());
        assertEquals("An internal error occurred", error.message());
    }

    @Test
    void v3ApplicationExceptionReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/missing-resource")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(404, error.getStatusCode());
        assertEquals("NOT_FOUND", error.getCode());
        assertEquals("Role not found", error.getMessage());
    }

    @Test
    void v3StaleClientVersionReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/settings-conflict")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(409, error.getStatusCode());
        assertEquals("CONFLICT", error.getCode());
        assertEquals("Settings version conflict", error.getMessage());
    }

    @Test
    void v3ConstraintViolationReturnsBinaryApiError() {
        MockHttpServletRequest request =
            new MockHttpServletRequest("GET", RESTMappingV3.PREFIX_MINECRAFT + "/validated-hours");
        request.addHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter())
            .handleConstraintViolation(new ConstraintViolationException("invalid", Set.of()), request);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(ProtobufMediaTypes.APPLICATION_X_PROTOBUF, response.getHeaders().getContentType());
        ApiError error = (ApiError) response.getBody();
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertEquals("Invalid data provided.", error.getMessage());
    }

    @Test
    void v3HandlerMethodValidationReturnsBinaryApiError() {
        MockHttpServletRequest request =
            new MockHttpServletRequest("GET", RESTMappingV3.PREFIX_MINECRAFT + "/validated-hours");
        request.addHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter())
            .handleHandlerMethodValidation(null, request);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(ProtobufMediaTypes.APPLICATION_X_PROTOBUF, response.getHeaders().getContentType());
        ApiError error = (ApiError) response.getBody();
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertEquals("Invalid data provided.", error.getMessage());
    }

    @Test
    void v3BodyCutOffAtTheCapReturnsBinaryPayloadTooLarge() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", RESTMappingV3.PREFIX_MINECRAFT + "/echo");
        request.addHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter())
            .handleNotReadable(oversizedBodyFailure(), request);

        assertEquals(413, response.getStatusCode().value());
        assertEquals(ProtobufMediaTypes.APPLICATION_X_PROTOBUF, response.getHeaders().getContentType());
        ApiError error = (ApiError) response.getBody();
        assertEquals(413, error.getStatusCode());
        assertEquals(RequestBodyTooLargeException.CODE, error.getCode());
        assertEquals(RequestBodyTooLargeException.MESSAGE, error.getMessage());
    }

    @Test
    void v1BodyCutOffAtTheCapReturnsJsonPayloadTooLarge() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/settings/ticket-forms");
        request.addHeader("Accept", MediaType.APPLICATION_JSON_VALUE);
        GlobalExceptionHandler handler = new GlobalExceptionHandler(new ProtobufErrorResponseWriter());

        for (ResponseEntity<?> response : List.of(
            handler.handleNotReadable(oversizedBodyFailure(), request),
            handler.handleBodyTooLarge(new RequestBodyTooLargeException(), request))) {
            assertEquals(413, response.getStatusCode().value());
            ErrorResponseDTO error = (ErrorResponseDTO) response.getBody();
            assertEquals(413, error.status());
            assertEquals(RequestBodyTooLargeException.CODE, error.code());
            assertEquals(RequestBodyTooLargeException.MESSAGE, error.message());
        }
    }

    @Test
    void anUnreadableBodyWithinTheCapStaysAnInvalidArgument() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/settings/ticket-forms");
        request.addHeader("Accept", MediaType.APPLICATION_JSON_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter()).handleNotReadable(
            new HttpMessageNotReadableException("bad", new IOException("broken"), new MockHttpInputMessage(new byte[0])),
            request);

        assertEquals(400, response.getStatusCode().value());
        assertEquals("INVALID_ARGUMENT", ((ErrorResponseDTO) response.getBody()).code());
    }

    private static HttpMessageNotReadableException oversizedBodyFailure() {
        return new HttpMessageNotReadableException("I/O error while reading input message",
            new RequestBodyTooLargeException(), new MockHttpInputMessage(new byte[0]));
    }

    @Test
    void v3QueryParamTypeMismatchReturnsBinaryApiError() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/validated-hours")
                .queryParam("hours", "abc")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertEquals("Invalid value for parameter: hours", error.getMessage());
    }

    @Test
    void v3MethodNotSupportedReturnsBinaryApiError() {
        MockHttpServletRequest request =
            new MockHttpServletRequest("GET", RESTMappingV3.PREFIX_MINECRAFT + "/echo");
        request.addHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter()).handleMethodNotSupported(
            new HttpRequestMethodNotSupportedException("GET"),
            request
        );

        assertEquals(405, response.getStatusCode().value());
        assertEquals(ProtobufMediaTypes.APPLICATION_X_PROTOBUF, response.getHeaders().getContentType());
        ApiError error = (ApiError) response.getBody();
        assertEquals(405, error.getStatusCode());
        assertEquals("METHOD_NOT_ALLOWED", error.getCode());
        assertEquals("HTTP method not supported: GET", error.getMessage());
    }

    @Test
    void v3ErrorDispatchReturnsBinaryApiError() throws Exception {
        MockHttpServletRequest request =
            new MockHttpServletRequest("GET", "/error");
        request.addHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, RESTMappingV3.PREFIX_MINECRAFT + "/missing");

        ResponseEntity<?> response = new CustomErrorController(new ProtobufErrorResponseWriter()).handleError(request);

        assertEquals(404, response.getStatusCode().value());
        assertEquals(ProtobufMediaTypes.APPLICATION_X_PROTOBUF, response.getHeaders().getContentType());
        ApiError error = (ApiError) response.getBody();
        assertEquals(404, error.getStatusCode());
        assertEquals("NOT_FOUND", error.getCode());
        assertEquals("The requested resource was not found.", error.getMessage());
    }

    @Test
    void malformedAcceptHeaderFallsBackToJsonErrorInsteadOfThrowing() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.addHeader("Accept", "text/plain;q=abc");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 401);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/unknown");

        ResponseEntity<?> response = new CustomErrorController(new ProtobufErrorResponseWriter()).handleError(request);

        assertEquals(401, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertTrue(response.getBody() instanceof ErrorResponseDTO);
        ErrorResponseDTO error = (ErrorResponseDTO) response.getBody();
        assertEquals(401, error.status());
        assertEquals("Unauthorized", error.error());
    }

    @Test
    void anUnservableAcceptHeaderAnswersNotAcceptableWithAJsonErrorBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/settings-like").accept(MediaType.IMAGE_PNG))
            .andExpect(status().isNotAcceptable())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals(406, error.status());
        assertEquals("NOT_ACCEPTABLE", error.code());
    }

    @Test
    void anApplicationErrorIsWrittenAsJsonWhateverTheClientAccepts() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/coded-conflict").accept(MediaType.IMAGE_PNG))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("SETUP_CODE_STILL_VALID", error.code());
    }

    @Test
    void aRetryAfterErrorIsWrittenAsJsonWhateverTheClientAccepts() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/cooldown").accept(MediaType.IMAGE_PNG))
            .andExpect(status().isTooManyRequests())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        assertEquals("91", result.getResponse().getHeader("Retry-After"));
        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("SETUP_CODE_COOLDOWN", error.code());
    }

    @Test
    void theErrorDispatchFixesTheJsonContentType() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.addHeader("Accept", MediaType.IMAGE_PNG_VALUE);
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/v1/public/missing");

        ResponseEntity<?> response = new CustomErrorController(new ProtobufErrorResponseWriter()).handleError(request);

        assertEquals(404, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertEquals("NOT_FOUND", ((ErrorResponseDTO) response.getBody()).code());
    }

    @Test
    void aRecordAccessChallengeFixesItsContentType() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/public/tickets/T-1");
        request.addHeader("Accept", MediaType.IMAGE_PNG_VALUE);

        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter())
            .handleRecordAccessRequired(new RecordAccessRequiredException("T-1", null, "Verify"), request);

        assertEquals(403, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertTrue(response.getBody() instanceof TicketVerificationRequiredResponse);
    }

    @Test
    void v1ApplicationExceptionStillReturnsJsonError() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/minecraft/missing-resource")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER
            .readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals(404, error.status());
        assertEquals("Role not found", error.error());
    }

    @Test
    void v1QueryParamTypeMismatchStillReturnsJsonError() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/minecraft/validated-hours")
                .queryParam("hours", "abc")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER
            .readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals(400, error.status());
        assertEquals("Invalid value for parameter: hours", error.error());
    }

    @Test
    void v1JsonErrorsCarryTheMachineCode() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/coded-conflict").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isConflict())
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("SETUP_CODE_STILL_VALID", error.code());
        assertEquals("Still valid", error.message());
        assertNull(error.retryAfterSeconds());
    }

    @Test
    void v1JsonErrorsWithoutASpecificCodeCarryTheStatusCode() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/minecraft/missing-resource").accept(MediaType.APPLICATION_JSON)).andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("NOT_FOUND", error.code());
    }

    @Test
    void aCooldownAnswersWithRetryAfterInTheHeaderAndTheBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/cooldown").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isTooManyRequests())
            .andReturn();

        assertEquals("91", result.getResponse().getHeader("Retry-After"));
        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("SETUP_CODE_COOLDOWN", error.code());
        assertEquals(91L, error.retryAfterSeconds());
    }

    @Test
    void aFieldProblemIsNamedInTheJsonBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/public/field-problem").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andReturn();

        ErrorResponseDTO error = ApplicationJson.MAPPER.readValue(result.getResponse().getContentAsByteArray(), ErrorResponseDTO.class);
        assertEquals("LIVE_RULE_INVALID", error.code());
        assertEquals(List.of(new FieldProblem("rules.regex_rules[1]", "the pattern is invalid", "INVALID_PATTERN")), error.fieldViolations());
    }

    @Test
    void aFieldProblemIsNamedInTheProtobufBody() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/field-problem"))
            .andExpect(status().isBadRequest())
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals("LIVE_RULE_INVALID", error.getCode());
        assertEquals(List.of(FieldViolation.newBuilder().setField("rules.regex_rules[1]").setMessage("the pattern is invalid")
            .setCode("INVALID_PATTERN").build()), error.getFieldViolationsList());
    }

    @Test
    void aProtobufCooldownCarriesRetryMetadata() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/cooldown"))
            .andExpect(status().isTooManyRequests())
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals("SETUP_CODE_COOLDOWN", error.getCode());
        assertEquals(91L, error.getRetryMetadata().getRetryAfterSeconds());
        assertEquals("91", result.getResponse().getHeader("Retry-After"));
    }

    @Controller
    @Validated
    static class ProtoTestController {
        @GetMapping("/v1/public/settings-like")
        @ResponseBody
        SimpleResponse settingsLike() {
            return SimpleResponse.newBuilder().setSuccess(true).build();
        }

        @PostMapping("/v1/public/player-login")
        @ResponseBody
        SimpleResponse publicPlayerLogin(@RequestBody PlayerLoginRequest request) {
            return SimpleResponse.newBuilder().setSuccess(true).build();
        }

        @GetMapping("/v1/public/illegal-argument")
        @ResponseBody
        SimpleResponse illegalArgument() {
            throw new IllegalArgumentException("an internal detail");
        }

        @GetMapping("/v1/public/coded-conflict")
        @ResponseBody
        SimpleResponse codedConflict() {
            throw new ConflictException("Still valid", "SETUP_CODE_STILL_VALID");
        }

        @GetMapping({"/v1/public/cooldown", RESTMappingV3.PREFIX_MINECRAFT + "/cooldown"})
        @ResponseBody
        SimpleResponse cooldown() {
            throw new TooManyRequestsException("Wait", "SETUP_CODE_COOLDOWN", Duration.ofMillis(90_001));
        }

        @GetMapping({"/v1/public/field-problem", RESTMappingV3.PREFIX_MINECRAFT + "/field-problem"})
        @ResponseBody
        SimpleResponse fieldProblem() {
            throw new FieldValidationException("Rule invalid", "LIVE_RULE_INVALID",
                List.of(new FieldProblem("rules.regex_rules[1]", "the pattern is invalid", "INVALID_PATTERN")));
        }

        @PostMapping(
            value = RESTMappingV3.PREFIX_MINECRAFT + "/echo",
            consumes = "application/x-protobuf",
            produces = "application/x-protobuf"
        )
        @ResponseBody
        SimpleResponse echo(@RequestBody SimpleResponse request) {
            return request;
        }

        @PostMapping(
            value = RESTMappingV3.PREFIX_MINECRAFT + "/player-login",
            consumes = "application/x-protobuf",
            produces = "application/x-protobuf"
        )
        @ResponseBody
        SimpleResponse playerLogin(@RequestBody PlayerLoginRequest request) {
            return SimpleResponse.newBuilder().setSuccess(true).build();
        }

        @PostMapping(
            value = RESTMappingV3.PREFIX_MINECRAFT + "/not-acceptable",
            consumes = "application/x-protobuf",
            produces = "application/x-protobuf"
        )
        @ResponseBody
        SimpleResponse notAcceptable(@RequestBody SimpleResponse request) throws HttpMediaTypeNotAcceptableException {
            throw new HttpMediaTypeNotAcceptableException("Not acceptable");
        }

        @GetMapping({
            RESTMappingV3.PREFIX_MINECRAFT + "/missing-resource",
            "/v1/minecraft/missing-resource"
        })
        @ResponseBody
        SimpleResponse missingResource() {
            throw new ResourceNotFoundException("Role not found");
        }

        @GetMapping({
            RESTMappingV3.PREFIX_MINECRAFT + "/validated-hours",
            "/v1/minecraft/validated-hours"
        })
        @ResponseBody
        SimpleResponse validatedHours(@RequestParam @Min(1) @Max(8760) int hours) {
            return SimpleResponse.newBuilder().setSuccess(true).build();
        }

        @GetMapping(RESTMappingV3.PREFIX_MINECRAFT + "/settings-conflict")
        @ResponseBody
        SimpleResponse settingsConflict() {
            throw new StaleClientVersionException("Settings version conflict", 7);
        }
    }
}
