package com.venuelookup.common.exception;

public record FieldViolation(String field, String code, String message) {
}
