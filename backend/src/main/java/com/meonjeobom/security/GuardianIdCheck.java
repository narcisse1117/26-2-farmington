package com.meonjeobom.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;

/**
 * 요청 본문의 guardianId 는 로그인한 자녀와 같아야 한다 (남의 이름으로 투표·거절·동의 못 하게).
 * 토큰 없는 요청(auth.required=false)과 관제 키 요청은 그대로 둔다.
 */
@ControllerAdvice
public class GuardianIdCheck extends RequestBodyAdviceAdapter {
    @Override
    public boolean supports(MethodParameter p, Type t, Class<? extends HttpMessageConverter<?>> c) {
        return p.getParameterType().isRecord();
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage in, MethodParameter p, Type t, Class<? extends HttpMessageConverter<?>> c) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a)) return body;
        HttpServletRequest req = a.getRequest();
        Sessions.Identity me = AppAuth.identity(req);
        if (me == null || body == null) return body;
        for (RecordComponent rc : body.getClass().getRecordComponents()) {
            if (!rc.getName().equals("guardianId")) continue;
            try {
                Object v = rc.getAccessor().invoke(body);
                if (v instanceof Number n && n.longValue() != 0 && !me.guardian(n.longValue()))
                    throw new Forbidden("로그인한 사람 이름으로만 할 수 있어요");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return body;
    }
}
