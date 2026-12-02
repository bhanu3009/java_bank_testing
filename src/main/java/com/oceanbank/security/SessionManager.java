package com.oceanbank.security;

import com.oceanbank.exception.BankingException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Manages server-side HTTP session authentication state and protects against session fixation.
 */
@Component
public class SessionManager {

    public static final String SESSION_CUSTOMER_ID = "OCEANBANK_CUSTOMER_ID";

    public void establishSession(HttpServletRequest request, Long customerId) {
        HttpSession existing = request.getSession(false);
        if (existing != null) {
            existing.invalidate();
        }
        HttpSession fresh = request.getSession(true);
        fresh.setAttribute(SESSION_CUSTOMER_ID, customerId);
    }

    public Long requireAuthenticatedCustomerId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new BankingException(HttpStatus.UNAUTHORIZED, "Please sign in to access your account");
        }
        Object attribute = session.getAttribute(SESSION_CUSTOMER_ID);
        if (!(attribute instanceof Long customerId)) {
            throw new BankingException(HttpStatus.UNAUTHORIZED, "Please sign in to access your account");
        }
        return customerId;
    }

    public void clearSession(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        Cookie cookie = new Cookie("JSESSIONID", "");
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(0);
        response.addCookie(cookie);
    }
}
