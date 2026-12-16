package com.meonjeobom.incident;

/** 이미 진행 중인 사고가 있을 때 → 409 {"error": ..., "incidentId": n} */
public class IncidentException extends RuntimeException {
    public final long incidentId;
    public IncidentException(String message, long incidentId) { super(message); this.incidentId = incidentId; }
}
