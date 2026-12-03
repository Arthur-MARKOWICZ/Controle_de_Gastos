package br.com.controlegastos.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** ADR-0037: o application.yml base (produção) não serve o contrato nem o Swagger UI. */
class ApiDocsProductionDefaultTest {

    @Test
    @DisplayName("documentação OpenAPI desabilitada por padrão")
    void apiDocsDisabledByDefault() throws Exception {
        try (InputStream in = new ClassPathResource("application.yml").getInputStream()) {
            Map<?, ?> springdoc = (Map<?, ?>) new Yaml().<Map<?, ?>>load(in).get("springdoc");

            assertThat(((Map<?, ?>) springdoc.get("api-docs")).get("enabled")).isEqualTo(false);
            assertThat(((Map<?, ?>) springdoc.get("swagger-ui")).get("enabled")).isEqualTo(false);
        }
    }
}
