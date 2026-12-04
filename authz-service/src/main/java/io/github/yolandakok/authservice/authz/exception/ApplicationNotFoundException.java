package io.github.yolandakok.authservice.authz.exception;

public class ApplicationNotFoundException extends RuntimeException {

    public ApplicationNotFoundException(String key) {
        super("Application '" + key + "' not found");
    }
}
