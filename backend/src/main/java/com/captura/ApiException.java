package com.captura;

import org.springframework.http.HttpStatus;

class ApiException extends RuntimeException {
    final HttpStatus status;
    ApiException(HttpStatus status, String message) { super(message); this.status = status; }
    static ApiException bad(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }
    static ApiException notFound() { return new ApiException(HttpStatus.NOT_FOUND, "Not found."); }
    static ApiException unauthorized() { return new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in to continue."); }
}
