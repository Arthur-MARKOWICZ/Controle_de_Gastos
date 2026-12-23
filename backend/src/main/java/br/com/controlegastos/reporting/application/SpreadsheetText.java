package br.com.controlegastos.reporting.application;

final class SpreadsheetText {

    private SpreadsheetText() {
    }

    /** Neutraliza prefixos que planilhas interpretam como fórmula (OWASP CSV injection). */
    static String safe(String value) {
        if (value != null && !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) return "'" + value;
        return value;
    }
}
