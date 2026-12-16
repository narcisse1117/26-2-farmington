package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** 잘못된 요청은 400 + {"error": "이유"}. 예상 못 한 오류는 500 + 짧은 말 (예외 이름·SQL 은 로그에만) */
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
public class ApiErrors {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class, IllegalArgumentException.class,
            org.springframework.web.bind.MethodArgumentNotValidException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> badValue(Exception e) { return Map.of("error", "요청 값이 올바르지 않아요"); }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public Map<String, String> method(Exception e) { return Map.of("error", "이 주소는 이 방식으로 부를 수 없어요"); }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(Exception e) { return Map.of("error", "없는 주소예요"); }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    @ResponseStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    public Map<String, String> media(Exception e) { return Map.of("error", "본문은 JSON 으로 보내 주세요"); }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<Map<String, String>> status(org.springframework.web.server.ResponseStatusException e) {
        return org.springframework.http.ResponseEntity.status(e.getStatusCode()).body(Map.of("error", e.getReason() == null ? "요청을 처리할 수 없어요" : e.getReason()));
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, String> unknown(Exception e) {
        String id = Long.toString(System.nanoTime() % 1_000_000, 36);
        log.error("처리 못 한 오류 [{}]", id, e);
        return Map.of("error", "잠시 문제가 생겼어요. 다시 해 주세요 (" + id + ")");
    }

    @ExceptionHandler(CareException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> care(CareException e) { return Map.of("error", e.getMessage()); }

    /** 진행 중인 사고가 이미 있음 → 409 */
    @ExceptionHandler(IncidentException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, Object> incident(IncidentException e) { return Map.of("error", e.getMessage(), "incidentId", e.incidentId); }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> tooBig(Exception e) { return Map.of("error", "캡처가 너무 커요. 한 장 15MB, 모두 합쳐 20MB까지 올릴 수 있어요"); }

    @ExceptionHandler(com.meonjeobom.security.Forbidden.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Map<String, String> forbidden(RuntimeException e) { return Map.of("error", e.getMessage()); }

    @ExceptionHandler(com.meonjeobom.security.TooMany.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public Map<String, String> tooMany(RuntimeException e) { return Map.of("error", e.getMessage()); }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> body(HttpMessageNotReadableException e) { return Map.of("error", "요청 본문을 읽을 수 없음"); }
}
