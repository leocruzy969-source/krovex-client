package com.krovex.client.account;

/** Says what went wrong in words for the player; {@code signInAgain}: only a new Microsoft sign-in helps. */
public final class AccountException extends Exception {
    public final boolean signInAgain;

    public AccountException(String message) { this(message, false); }

    public AccountException(String message, boolean signInAgain) {
        super(message);
        this.signInAgain = signInAgain;
    }
}
