package com.ssafy.enterprise.guide.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.application.ApplicationController;
import com.ssafy.enterprise.application.ApplicationGuideController;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;
import com.ssafy.enterprise.experience.ExperienceController;
import com.ssafy.enterprise.experience.GuideInterviewController;
import com.ssafy.enterprise.experience.GuideInterviewRefinementController;

@RestControllerAdvice(assignableTypes = {GuideController.class, GuideQueryController.class, ApplicationController.class, ApplicationGuideController.class, ExperienceController.class, GuideInterviewController.class, GuideInterviewRefinementController.class})
public class GuideApiExceptionHandler {

    @ExceptionHandler(GuideGenerationException.class)
    public ResponseEntity<ErrorBody> guideFailure(GuideGenerationException exception) {
        HttpStatus status = switch (exception.code()) {
            case "ERR_INVALID_INPUT", "ERR_POSTING_TEXT_REQUIRED" -> HttpStatus.BAD_REQUEST;
            case "ERR_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "ERR_REVISION_CONFLICT" -> HttpStatus.CONFLICT;
            case "ERR_DOCUMENT_UNREADABLE" -> HttpStatus.UNPROCESSABLE_ENTITY;
            case "ERR_AI_INVALID_RESULT" -> HttpStatus.BAD_GATEWAY;
            case "ERR_AI_UNAVAILABLE", "ERR_DB_UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
        if (status == HttpStatus.INTERNAL_SERVER_ERROR) return internalFailure();
        return error(status, exception.code(), exception.getMessage());
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<ErrorBody> databaseFailure(Exception exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "ERR_DB_UNAVAILABLE", "Database operation could not be completed.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorBody> statusFailure(ResponseStatusException exception) {
        var status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null || status.is5xxServerError()) return internalFailure();
        String code = switch (status) {
            case BAD_REQUEST -> "ERR_INVALID_INPUT";
            case NOT_FOUND -> "ERR_NOT_FOUND";
            case CONFLICT -> "ERR_EXPERIENCE_CONFLICT";
            default -> "ERR_REQUEST_FAILED";
        };
        return error(status, code, "Request could not be completed. Check the selected experience and input.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorBody> unreadableRequest(Exception exception) {
        return error(HttpStatus.BAD_REQUEST, "ERR_INVALID_INPUT", "Request body and path IDs must be valid.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorBody> unsupportedContentType(HttpMediaTypeNotSupportedException exception) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "ERR_UNSUPPORTED_MEDIA_TYPE", "Content-Type must be application/json.");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorBody> unacceptableResponse(HttpMediaTypeNotAcceptableException exception) {
        return error(HttpStatus.NOT_ACCEPTABLE, "ERR_NOT_ACCEPTABLE", "Response media type is application/json.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorBody> unsupportedMethod(HttpRequestMethodNotSupportedException exception) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "ERR_METHOD_NOT_ALLOWED", "HTTP method is not supported for this endpoint.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorBody> unexpectedFailure(Exception exception) {
        return internalFailure();
    }

    private ResponseEntity<ErrorBody> internalFailure() {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "ERR_INTERNAL_ERROR", "An internal error occurred while processing the guide.");
    }

    private ResponseEntity<ErrorBody> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorBody(code, message));
    }

    public record ErrorBody(String code, String message) {
    }
}
