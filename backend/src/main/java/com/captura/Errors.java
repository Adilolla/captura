package com.captura;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.util.Map;

@RestControllerAdvice
class Errors {
    @ExceptionHandler(ApiException.class) ResponseEntity<Map<String,String>> known(ApiException e) { return ResponseEntity.status(e.status).contentType(MediaType.APPLICATION_JSON).body(Map.of("error",e.getMessage())); }
    @ExceptionHandler(NoResourceFoundException.class) ResponseEntity<Map<String,String>> missing() { return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body(Map.of("error","Not found.")); }
    @ExceptionHandler(HttpMessageNotReadableException.class) ResponseEntity<Map<String,String>> invalidBody() { return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(Map.of("error","Check the request and try again.")); }
    @ExceptionHandler(Exception.class) ResponseEntity<Map<String,String>> unknown(Exception e) { return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_JSON).body(Map.of("error","Something went wrong. Please try again.")); }
}
