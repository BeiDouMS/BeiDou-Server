package org.gms.exception;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.UUID;
import java.util.regex.Pattern;

@RestControllerAdvice
public class GlobalExceptionHandler extends RequestBodyAdviceAdapter {
    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String REQUEST_ID = GlobalExceptionHandler.class.getName() + ".requestId";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,96}");

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return SubmitBody.class.isAssignableFrom(parameter.getParameterType());
    }

    /** 只保存请求号。异常处理不得重新读取或解析含有密码、兑换码的请求体。 */
    @Override
    public Object afterBodyRead(Object body, HttpInputMessage input, MethodParameter parameter, Type type,
                                Class<? extends HttpMessageConverter<?>> converterType) {
        if (body instanceof SubmitBody<?> submit && submit.getRequestId() != null
                && SAFE_ID.matcher(submit.getRequestId()).matches()
                && RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            attributes.getRequest().setAttribute(REQUEST_ID, submit.getRequestId());
        }
        return body;
    }

    @ExceptionHandler(BizException.class)
    public ResultBody<Object> bizExceptionHandler(HttpServletRequest request, BizException error) {
        // 业务消息用于响应。日志只记稳定的错误码，不写入动态消息或客户端提供的标识。
        int code = error.getErrorCode() == null ? BizExceptionEnum.ILLEGAL_PARAMETERS.getResultCode() : error.getErrorCode();
        logger.debug("Web request rejected with business code {}", code);
        ResultBody<Object> result = new ResultBody<>();
        result.setCode(code);
        result.setMessage(error.getErrorMsg());
        result.setResponseId(responseId(request));
        return result;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResultBody<Object> unreadableBody(HttpServletRequest request) {
        return failure(request, BizExceptionEnum.BODY_NOT_MATCH);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResultBody<Object> exceptionHandler(HttpServletRequest request, RuntimeException error) {
        logFailure(error);
        return failure(request, BizExceptionEnum.BODY_NOT_MATCH);
    }

    @ExceptionHandler(ServletException.class)
    public ResultBody<Object> exceptionHandler(HttpServletRequest request, ServletException error) {
        logger.debug("Web request rejected: {}", error.getClass().getSimpleName());
        return failure(request, BizExceptionEnum.REQUEST_METHOD_SUPPORT);
    }

    @ExceptionHandler(Exception.class)
    public ResultBody<Object> exceptionHandler(HttpServletRequest request, Exception error) {
        logFailure(error);
        return failure(request, BizExceptionEnum.INTERNAL_SERVER_ERROR);
    }

    private static void logFailure(Exception error) {
        // 保留异常类型和首个业务代码位置。异常消息、cause 及 suppressed 均可能包含参数原文。
        for (StackTraceElement frame : error.getStackTrace()) {
            if (frame.getClassName().startsWith("org.gms.")) {
                logger.error("Web request failed: {} at {}.{}:{}", error.getClass().getName(),
                        frame.getClassName(), frame.getMethodName(), frame.getLineNumber());
                return;
            }
        }
        logger.error("Web request failed: {}", error.getClass().getName());
    }

    private static ResultBody<Object> failure(HttpServletRequest request, BizExceptionEnum error) {
        var result = new ResultBody<Object>(error);
        result.setResponseId(responseId(request));
        return result;
    }

    private static String responseId(HttpServletRequest request) {
        return request.getAttribute(REQUEST_ID) instanceof String id ? id : UUID.randomUUID().toString();
    }
}
