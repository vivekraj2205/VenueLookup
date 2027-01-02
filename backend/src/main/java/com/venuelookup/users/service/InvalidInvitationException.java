package com.venuelookup.users.service;

public class InvalidInvitationException extends RuntimeException {
    public InvalidInvitationException() { super("A valid invitation is required for this account."); }
}
