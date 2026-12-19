package com.agricontract.user.application.exception;

// 413: larger than 10 MiB.
public class KycFileTooLargeException extends RuntimeException {
    public KycFileTooLargeException() {
        super("The file is larger than 10 MiB");
    }
}
