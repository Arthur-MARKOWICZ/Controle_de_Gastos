package br.com.controlegastos.reporting.application;

import java.util.Set;

public enum ReportType {
    EXPENSES_BY_PURPOSE("gastos-por-tipo", false, ReportFormat.CSV, ReportFormat.XLSX),
    LIMIT_EXCEEDED_MONTHS("limites-extrapolados", true, ReportFormat.CSV, ReportFormat.XLSX),
    GOALS_BELOW_TARGET("metas-abaixo", true, ReportFormat.CSV, ReportFormat.XLSX),
    PERIOD_SUMMARY("resumo-do-periodo", true, ReportFormat.PDF, ReportFormat.XLSX),
    TAX_SUPPORT("apoio-ir", false, ReportFormat.PDF, ReportFormat.XLSX);

    private final String filenamePrefix;
    private final boolean monthly;
    private final Set<ReportFormat> formats;

    ReportType(String filenamePrefix, boolean monthly, ReportFormat... formats) {
        this.filenamePrefix = filenamePrefix;
        this.monthly = monthly;
        this.formats = Set.of(formats);
    }

    public String filenamePrefix() { return filenamePrefix; }
    public boolean monthly() { return monthly; }

    public void require(ReportFormat format) {
        if (!formats.contains(format)) throw new IllegalArgumentException("Formato não oferecido para este relatório");
    }
}
