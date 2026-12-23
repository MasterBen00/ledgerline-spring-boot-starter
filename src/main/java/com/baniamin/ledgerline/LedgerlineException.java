package com.baniamin.ledgerline;

/** Ledgerline refused a request, or could not be reached. */
public class LedgerlineException extends RuntimeException {
    private final int status;
    private final String code;

    public LedgerlineException(int status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    /** The HTTP status, or 0 when there was no answer. */
    public int status() { return status; }

    /** A fixed text such as {@code not_found} to decide on. The message is for people. */
    public String code() { return code; }
}
