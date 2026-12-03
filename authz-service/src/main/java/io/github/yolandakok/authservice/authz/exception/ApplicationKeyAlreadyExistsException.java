package io.github.yolandakok.authservice.authz.exception;

public class ApplicationKeyAlreadyExistsException extends RuntimeException {

    public ApplicationKeyAlreadyExistsException(String key) {
        super("An application with key '" + key + "' already exists");
    }
}
