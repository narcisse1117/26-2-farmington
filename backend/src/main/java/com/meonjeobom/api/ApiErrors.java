package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** 잘못된 요청은 400 + {"error": "이유"} */
@RestControllerAdvice
public class ApiErrors {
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
