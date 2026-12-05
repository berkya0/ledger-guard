package com.berkaykomur.auditorservice.exception;

public class IncidentNotFoundException extends BusinessException {

    public IncidentNotFoundException(String message) {
        super("INCIDENT_NOT_FOUND", message);
    }
}