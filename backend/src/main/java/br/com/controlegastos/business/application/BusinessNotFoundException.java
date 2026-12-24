package br.com.controlegastos.business.application;

public class BusinessNotFoundException extends RuntimeException {

    private final String code;

    public BusinessNotFoundException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
