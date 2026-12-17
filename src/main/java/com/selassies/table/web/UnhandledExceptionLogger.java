package com.selassies.table.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Logs a failure that nothing else handled, tied to its request, and leaves the response alone. It runs
 * last because a catch-all handler would also change the error bodies of the older routes. The message is
 * left out, since it could hold guest details; the server logs the stack trace separately.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class UnhandledExceptionLogger implements HandlerExceptionResolver {

    private static final Logger log = LoggerFactory.getLogger(UnhandledExceptionLogger.class);

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
                                         Object handler, Exception ex) {
        log.error("request_failed method={} path={} exception={}",
                request.getMethod(), request.getRequestURI(), ex.getClass().getSimpleName());
        return null;
    }
}
