package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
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

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> body(HttpMessageNotReadableException e) { return Map.of("error", "요청 본문을 읽을 수 없음"); }
}
